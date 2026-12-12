package com.jei.ecommerce.cart.api;

import java.util.Objects;
import java.util.UUID;

public record CartLineItem(UUID skuId, int quantity) {

  public CartLineItem {
    Objects.requireNonNull(skuId, "skuId must not be null");
    if (quantity <= 0) {
      throw new IllegalArgumentException("cart line quantity must be positive");
    }
  }
}
