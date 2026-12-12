package com.jei.ecommerce.order.internal.models;

import java.util.UUID;

public record OrderItemView(
    UUID id,
    UUID skuId,
    UUID productId,
    String productName,
    String skuCode,
    long unitPriceMinor,
    int quantity,
    long lineTotalMinor) {

  public static OrderItemView from(OrderItem item) {
    return new OrderItemView(
        item.getId(),
        item.getSkuId(),
        item.getProductId(),
        item.getProductNameSnapshot(),
        item.getSkuCodeSnapshot(),
        item.getUnitPriceMinor(),
        item.getQuantity(),
        item.getLineTotalMinor());
  }
}
