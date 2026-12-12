package com.jei.ecommerce.inventory.api;

import java.util.UUID;

public record StockSnapshot(UUID skuId, int availableQty, int reservedQty, boolean inStock) {

  public static StockSnapshot of(UUID skuId, int availableQty, int reservedQty) {
    return new StockSnapshot(skuId, availableQty, reservedQty, availableQty > 0);
  }
}
