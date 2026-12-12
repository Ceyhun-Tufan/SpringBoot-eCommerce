package com.jei.ecommerce.inventory.internal.web;

import com.jei.ecommerce.inventory.api.StockSnapshot;
import java.util.UUID;

public record InventoryResponse(UUID skuId, int availableQty, int reservedQty, boolean inStock) {

  public static InventoryResponse from(StockSnapshot snapshot) {
    return new InventoryResponse(
        snapshot.skuId(), snapshot.availableQty(), snapshot.reservedQty(), snapshot.inStock());
  }
}
