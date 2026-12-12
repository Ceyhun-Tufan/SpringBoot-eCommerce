package com.jei.ecommerce.inventory.internal.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jei.ecommerce.inventory.api.ReservationExpiredEvent;
import com.jei.ecommerce.inventory.api.ReservationLine;
import com.jei.ecommerce.inventory.internal.exceptions.InsufficientStockException;
import com.jei.ecommerce.inventory.internal.models.ReservationStatus;
import com.jei.ecommerce.inventory.internal.models.StockReservation;
import com.jei.ecommerce.inventory.internal.repositories.InventoryRepository;
import com.jei.ecommerce.inventory.internal.repositories.StockReservationRepository;
import com.jei.ecommerce.shared.metrics.BusinessMetrics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

  @Mock private InventoryRepository inventoryRepository;
  @Mock private StockReservationRepository reservationRepository;
  @Mock private ApplicationEventPublisher eventPublisher;

  private final Clock clock = Clock.fixed(Instant.parse("2026-12-12T02:00:00Z"), ZoneOffset.UTC);
  private InventoryService service;

  @BeforeEach
  void setUp() {
    service =
        new InventoryService(
            inventoryRepository,
            reservationRepository,
            eventPublisher,
            BusinessMetrics.noop(),
            clock);
  }

  @Test
  void aggregatesDuplicateSkusAndLocksInDeterministicAscendingOrder() {
    UUID skuA = UUID.fromString("00000000-0000-7000-8000-000000000001");
    UUID skuB = UUID.fromString("00000000-0000-7000-8000-000000000002");
    UUID orderId = UUID.randomUUID();
    Instant now = Instant.now(clock);

    when(reservationRepository.existsByOrderId(orderId)).thenReturn(false);
    when(inventoryRepository.reserveAtomically(skuA, 3, now)).thenReturn(1);
    when(inventoryRepository.reserveAtomically(skuB, 2, now)).thenReturn(1);

    // Input intentionally passes skuB before skuA and duplicates skuA
    service.reserveForOrder(
        orderId,
        List.of(
            new ReservationLine(skuB, 2),
            new ReservationLine(skuA, 1),
            new ReservationLine(skuA, 2)),
        Duration.ofMinutes(15));

    InOrder order = inOrder(inventoryRepository);
    order.verify(inventoryRepository).reserveAtomically(skuA, 3, now);
    order.verify(inventoryRepository).reserveAtomically(skuB, 2, now);
  }

  @Test
  void throwsInsufficientStockWhenAtomicUpdateAffectsZeroRows() {
    UUID skuId = UUID.randomUUID();
    UUID orderId = UUID.randomUUID();
    Instant now = Instant.now(clock);

    when(reservationRepository.existsByOrderId(orderId)).thenReturn(false);
    when(inventoryRepository.reserveAtomically(skuId, 5, now)).thenReturn(0);

    assertThatThrownBy(
            () ->
                service.reserveForOrder(
                    orderId, List.of(new ReservationLine(skuId, 5)), Duration.ofMinutes(15)))
        .isInstanceOf(InsufficientStockException.class);

    verify(reservationRepository, never()).save(any());
  }

  @Test
  void skipsReservationWhenOrderAlreadyReservedIdempotently() {
    UUID orderId = UUID.randomUUID();
    when(reservationRepository.existsByOrderId(orderId)).thenReturn(true);

    service.reserveForOrder(
        orderId, List.of(new ReservationLine(UUID.randomUUID(), 1)), Duration.ofMinutes(15));

    verify(inventoryRepository, never()).reserveAtomically(any(), eq(1), any());
  }

  @Test
  void commitOnlyDecrementsReservedStockWhenAtomicTransitionSucceeds() {
    UUID orderId = UUID.randomUUID();
    UUID skuId = UUID.randomUUID();
    Instant now = Instant.now(clock);
    StockReservation reservation =
        StockReservation.createActive(orderId, skuId, 2, now.plusSeconds(600));

    when(reservationRepository.findAllByOrderIdOrderBySkuIdAsc(orderId))
        .thenReturn(List.of(reservation));
    when(reservationRepository.transitionFromActive(
            reservation.getId(), ReservationStatus.COMMITTED, now))
        .thenReturn(1);

    service.commitReservation(orderId);

    verify(inventoryRepository).commitReservedAtomically(skuId, 2, now);
  }

  @Test
  void expireOrderReservationReleasesStockAndPublishesOutboxEvent() {
    UUID orderId = UUID.randomUUID();
    UUID skuId = UUID.randomUUID();
    Instant now = Instant.now(clock);
    StockReservation expired =
        StockReservation.createActive(orderId, skuId, 4, now.minusSeconds(10));

    when(reservationRepository.findAllByOrderIdOrderBySkuIdAsc(orderId))
        .thenReturn(List.of(expired));
    when(reservationRepository.transitionFromActive(
            expired.getId(), ReservationStatus.EXPIRED, now))
        .thenReturn(1);

    boolean result = service.expireOrderReservation(orderId);

    assertThat(result).isTrue();
    verify(inventoryRepository).releaseReservedAtomically(skuId, 4, now);

    ArgumentCaptor<ReservationExpiredEvent> captor =
        ArgumentCaptor.forClass(ReservationExpiredEvent.class);
    verify(eventPublisher).publishEvent(captor.capture());
    assertThat(captor.getValue().orderId()).isEqualTo(orderId);
  }
}
