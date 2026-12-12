package com.jei.ecommerce.inventory.api;

import java.util.Objects;
import java.util.UUID;

public record ReservationLine(UUID skuId, int quantity) {

  public ReservationLine {
    Objects.requireNonNull(skuId, "skuId must not be null");
    if (quantity <= 0) {
      throw new IllegalArgumentException("reservation quantity must be positive");
    }
  }
}
