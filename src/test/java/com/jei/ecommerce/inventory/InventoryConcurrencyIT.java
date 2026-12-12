package com.jei.ecommerce.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.inventory.api.ReservationLine;
import com.jei.ecommerce.inventory.api.StockSnapshot;
import com.jei.ecommerce.inventory.internal.exceptions.InsufficientStockException;
import com.jei.ecommerce.inventory.internal.services.InventoryService;
import com.jei.ecommerce.inventory.internal.services.ReservationExpiryJob;
import com.jei.ecommerce.shared.utils.UuidV7Generator;
import com.jei.ecommerce.support.BaseIntegrationTest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class InventoryConcurrencyIT extends BaseIntegrationTest {

  @Autowired private InventoryService inventoryService;
  @Autowired private InventoryPort inventoryPort;
  @Autowired private ReservationExpiryJob reservationExpiryJob;
  @Autowired private JdbcTemplate jdbcTemplate;

  @Test
  void fiftyConcurrentVirtualThreadsCompetingForFiveUnitsNeverOversell() throws Exception {
    UUID skuId = UuidV7Generator.next();
    inventoryService.restock(skuId, 5);

    int threadCount = 50;
    CountDownLatch readyGate = new CountDownLatch(threadCount);
    CountDownLatch startGate = new CountDownLatch(1);
    AtomicInteger succeeded = new AtomicInteger();
    AtomicInteger insufficientStock = new AtomicInteger();
    AtomicInteger unexpectedFailures = new AtomicInteger();

    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<?>> futures = new ArrayList<>();
      for (int i = 0; i < threadCount; i++) {
        futures.add(
            executor.submit(
                () -> {
                  readyGate.countDown();
                  try {
                    startGate.await();
                    inventoryPort.reserveForOrder(
                        UuidV7Generator.next(),
                        List.of(new ReservationLine(skuId, 1)),
                        Duration.ofMinutes(15));
                    succeeded.incrementAndGet();
                  } catch (InsufficientStockException ex) {
                    insufficientStock.incrementAndGet();
                  } catch (Throwable ex) {
                    unexpectedFailures.incrementAndGet();
                  }
                }));
      }

      readyGate.await();
      startGate.countDown();
      for (Future<?> future : futures) {
        future.get();
      }
    }

    assertThat(unexpectedFailures.get()).isZero();
    assertThat(succeeded.get()).isEqualTo(5);
    assertThat(insufficientStock.get()).isEqualTo(45);

    StockSnapshot finalStock = inventoryPort.findStock(skuId).orElseThrow();
    assertThat(finalStock.availableQty()).isZero();
    assertThat(finalStock.reservedQty()).isEqualTo(5);
    assertThat(finalStock.inStock()).isFalse();
  }

  @Test
  void oppositeSkuOrderMultiItemCheckoutsDoNotDeadlock() throws Exception {
    UUID skuA = UuidV7Generator.next();
    UUID skuB = UuidV7Generator.next();
    inventoryService.restock(skuA, 20);
    inventoryService.restock(skuB, 20);

    int threads = 20;
    CountDownLatch readyGate = new CountDownLatch(threads);
    CountDownLatch startGate = new CountDownLatch(1);
    AtomicInteger succeeded = new AtomicInteger();
    AtomicInteger errors = new AtomicInteger();

    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<?>> futures = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        boolean reverseOrder = (i % 2 == 0);
        futures.add(
            executor.submit(
                () -> {
                  readyGate.countDown();
                  try {
                    startGate.await();
                    List<ReservationLine> lines =
                        reverseOrder
                            ? List.of(new ReservationLine(skuB, 1), new ReservationLine(skuA, 1))
                            : List.of(new ReservationLine(skuA, 1), new ReservationLine(skuB, 1));
                    inventoryPort.reserveForOrder(
                        UuidV7Generator.next(), lines, Duration.ofMinutes(15));
                    succeeded.incrementAndGet();
                  } catch (Throwable ex) {
                    errors.incrementAndGet();
                  }
                }));
      }

      readyGate.await();
      startGate.countDown();
      for (Future<?> future : futures) {
        future.get();
      }
    }

    assertThat(errors.get()).isZero();
    assertThat(succeeded.get()).isEqualTo(20);
    assertThat(inventoryPort.findStock(skuA).orElseThrow().availableQty()).isZero();
    assertThat(inventoryPort.findStock(skuB).orElseThrow().availableQty()).isZero();
  }

  @Test
  void expirySweeperReleasesAbandonedReservationsBackToAvailableStock() {
    UUID skuId = UuidV7Generator.next();
    UUID orderId = UuidV7Generator.next();
    inventoryService.restock(skuId, 10);
    inventoryPort.reserveForOrder(
        orderId, List.of(new ReservationLine(skuId, 4)), Duration.ofMinutes(15));

    // Backdate expires_at in DB to simulate an abandoned PENDING_PAYMENT order
    jdbcTemplate.update(
        "UPDATE stock_reservations SET expires_at = NOW() - INTERVAL '1 minute' WHERE order_id = ?",
        orderId);

    int expired = reservationExpiryJob.sweepExpiredReservations();

    assertThat(expired).isGreaterThanOrEqualTo(1);
    StockSnapshot afterExpiry = inventoryPort.findStock(skuId).orElseThrow();
    assertThat(afterExpiry.availableQty()).isEqualTo(10);
    assertThat(afterExpiry.reservedQty()).isZero();
  }
}
