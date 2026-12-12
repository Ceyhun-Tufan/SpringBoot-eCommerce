package com.jei.ecommerce.inventory.api;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface InventoryPort {

  Optional<StockSnapshot> findStock(UUID skuId);

  Map<UUID, StockSnapshot> findStockBySkuIds(Collection<UUID> skuIds);

  void reserveForOrder(UUID orderId, List<ReservationLine> lines, Duration ttl);

  void commitReservation(UUID orderId);

  void releaseReservation(UUID orderId);
}
