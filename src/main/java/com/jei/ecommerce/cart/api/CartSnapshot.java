package com.jei.ecommerce.cart.api;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record CartSnapshot(UUID userId, List<CartLineItem> items) {

  public CartSnapshot {
    Objects.requireNonNull(userId, "userId must not be null");
    items = items == null ? List.of() : List.copyOf(items);
  }

  public boolean isEmpty() {
    return items.isEmpty();
  }
}
