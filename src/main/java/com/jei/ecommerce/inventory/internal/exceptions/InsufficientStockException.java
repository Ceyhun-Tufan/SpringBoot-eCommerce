package com.jei.ecommerce.inventory.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.ConflictException;
import java.util.UUID;

public class InsufficientStockException extends ConflictException {

  public InsufficientStockException(UUID skuId, int requestedQuantity) {
    super(
        "INSUFFICIENT_STOCK",
        "Insufficient available stock for SKU %s (requested: %d)"
            .formatted(skuId, requestedQuantity));
  }
}
