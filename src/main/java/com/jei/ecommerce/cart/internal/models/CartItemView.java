package com.jei.ecommerce.cart.internal.models;

import java.util.Map;
import java.util.UUID;

public record CartItemView(
    UUID skuId,
    UUID productId,
    String productSlug,
    String productName,
    String skuCode,
    Map<String, String> attributes,
    int quantity,
    Long unitPriceMinor,
    Long lineTotalMinor,
    String currency,
    int availableQty,
    boolean purchasable,
    boolean inStockForQuantity,
    String unavailableReason) {

  public CartItemView {
    attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
  }
}
