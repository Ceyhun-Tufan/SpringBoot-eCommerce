package com.jei.ecommerce.inventory.internal.services;

import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.inventory.api.ReservationExpiredEvent;
import com.jei.ecommerce.inventory.api.ReservationLine;
import com.jei.ecommerce.inventory.api.StockSnapshot;
import com.jei.ecommerce.inventory.internal.exceptions.InsufficientStockException;
import com.jei.ecommerce.inventory.internal.models.InventoryItem;
import com.jei.ecommerce.inventory.internal.models.ReservationStatus;
import com.jei.ecommerce.inventory.internal.models.StockReservation;
import com.jei.ecommerce.inventory.internal.repositories.InventoryRepository;
import com.jei.ecommerce.inventory.internal.repositories.StockReservationRepository;
import com.jei.ecommerce.shared.exceptions.ResourceNotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryService implements InventoryPort {

  private final InventoryRepository inventoryRepository;
  private final StockReservationRepository reservationRepository;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true)
  public Optional<StockSnapshot> findStock(UUID skuId) {
    if (skuId == null) {
      return Optional.empty();
    }
    return inventoryRepository.findById(skuId).map(InventoryService::toSnapshot);
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, StockSnapshot> findStockBySkuIds(Collection<UUID> skuIds) {
    if (skuIds == null || skuIds.isEmpty()) {
      return Map.of();
    }
    Map<UUID, StockSnapshot> result = new LinkedHashMap<>();
    for (InventoryItem item : inventoryRepository.findAllBySkuIdIn(skuIds)) {
      result.put(item.getSkuId(), toSnapshot(item));
    }
    return result;
  }

  @Transactional(readOnly = true)
  public StockSnapshot getRequiredStock(UUID skuId) {
    return findStock(skuId).orElseThrow(() -> new ResourceNotFoundException("Inventory", skuId));
  }

  @Transactional
  public void ensureInitialized(UUID skuId) {
    Objects.requireNonNull(skuId, "skuId must not be null");
    if (inventoryRepository.existsById(skuId)) {
      return;
    }
    try {
      inventoryRepository.saveAndFlush(InventoryItem.initialize(skuId, 0));
    } catch (DataIntegrityViolationException ignored) {
      // Another thread initialized this SKU concurrently; idempotent no-op.
    }
  }

  @Transactional
  public StockSnapshot restock(UUID skuId, int quantityDelta) {
    Objects.requireNonNull(skuId, "skuId must not be null");
    if (quantityDelta <= 0) {
      throw new IllegalArgumentException("Restock quantity must be positive");
    }

    Instant now = Instant.now(clock);
    int updated = inventoryRepository.restockAtomically(skuId, quantityDelta, now);
    if (updated == 0) {
      try {
        InventoryItem created =
            inventoryRepository.saveAndFlush(InventoryItem.initialize(skuId, quantityDelta));
        return toSnapshot(created);
      } catch (DataIntegrityViolationException ex) {
        inventoryRepository.restockAtomically(skuId, quantityDelta, now);
      }
    }
    return getRequiredStock(skuId);
  }

  @Override
  @Transactional
  public void reserveForOrder(UUID orderId, List<ReservationLine> lines, Duration ttl) {
    Objects.requireNonNull(orderId, "orderId must not be null");
    Objects.requireNonNull(lines, "lines must not be null");
    Objects.requireNonNull(ttl, "ttl must not be null");
    if (lines.isEmpty()) {
      throw new IllegalArgumentException("Reservation must contain at least one SKU line");
    }
    if (ttl.isNegative() || ttl.isZero()) {
      throw new IllegalArgumentException("Reservation TTL must be positive");
    }

    // Idempotent guard: if this order already created reservations, do not double-reserve.
    if (reservationRepository.existsByOrderId(orderId)) {
      return;
    }

    // Aggregate duplicate SKUs and lock in deterministic ascending UUID order to prevent deadlocks.
    Map<UUID, Integer> quantitiesBySku = aggregateAndSort(lines);
    Instant now = Instant.now(clock);
    Instant expiresAt = now.plus(ttl);

    for (Map.Entry<UUID, Integer> entry : quantitiesBySku.entrySet()) {
      UUID skuId = entry.getKey();
      int qty = entry.getValue();
      int updated = inventoryRepository.reserveAtomically(skuId, qty, now);
      if (updated == 0) {
        throw new InsufficientStockException(skuId, qty);
      }
      reservationRepository.save(StockReservation.createActive(orderId, skuId, qty, expiresAt));
    }
  }

  @Override
  @Transactional
  public void commitReservation(UUID orderId) {
    Objects.requireNonNull(orderId, "orderId must not be null");
    Instant now = Instant.now(clock);
    List<StockReservation> reservations = reservationRepository.findAllByOrderIdOrderBySkuIdAsc(orderId);
    for (StockReservation reservation : reservations) {
      if (reservation.getStatus() != ReservationStatus.ACTIVE) {
        continue;
      }
      int transitioned =
          reservationRepository.transitionFromActive(
              reservation.getId(), ReservationStatus.COMMITTED, now);
      if (transitioned == 1) {
        inventoryRepository.commitReservedAtomically(
            reservation.getSkuId(), reservation.getQuantity(), now);
      }
    }
  }

  @Override
  @Transactional
  public void releaseReservation(UUID orderId) {
    Objects.requireNonNull(orderId, "orderId must not be null");
    releaseWithStatus(orderId, ReservationStatus.RELEASED, Instant.now(clock));
  }

  @Transactional(readOnly = true)
  public List<UUID> findExpiredOrderIds(int batchSize) {
    return reservationRepository.findExpiredOrderIds(
        Instant.now(clock), PageRequest.of(0, Math.max(1, batchSize)));
  }

  @Transactional
  public boolean expireOrderReservation(UUID orderId) {
    Objects.requireNonNull(orderId, "orderId must not be null");
    Instant now = Instant.now(clock);
    boolean expiredAny = releaseWithStatus(orderId, ReservationStatus.EXPIRED, now);
    if (expiredAny) {
      eventPublisher.publishEvent(new ReservationExpiredEvent(orderId, now));
    }
    return expiredAny;
  }

  private boolean releaseWithStatus(UUID orderId, ReservationStatus targetStatus, Instant now) {
    List<StockReservation> reservations = reservationRepository.findAllByOrderIdOrderBySkuIdAsc(orderId);
    boolean releasedAny = false;
    for (StockReservation reservation : reservations) {
      if (reservation.getStatus() != ReservationStatus.ACTIVE) {
        continue;
      }
      int transitioned =
          reservationRepository.transitionFromActive(reservation.getId(), targetStatus, now);
      if (transitioned == 1) {
        inventoryRepository.releaseReservedAtomically(
            reservation.getSkuId(), reservation.getQuantity(), now);
        releasedAny = true;
      }
    }
    return releasedAny;
  }

  static Map<UUID, Integer> aggregateAndSort(List<ReservationLine> lines) {
    Map<UUID, Integer> sorted = new TreeMap<>(java.util.Comparator.comparing(UUID::toString));
    for (ReservationLine line : lines) {
      sorted.merge(line.skuId(), line.quantity(), Math::addExact);
    }
    return sorted;
  }

  private static StockSnapshot toSnapshot(InventoryItem item) {
    return StockSnapshot.of(item.getSkuId(), item.getAvailableQty(), item.getReservedQty());
  }
}
