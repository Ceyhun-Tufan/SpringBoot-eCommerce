package com.jei.ecommerce.cart.internal.models;

import java.util.List;

public record CartView(
    List<CartItemView> items,
    int totalItemCount,
    long subtotalMinor,
    String currency,
    boolean hasUnavailableItems) {

  public CartView {
    items = items == null ? List.of() : List.copyOf(items);
  }
}
