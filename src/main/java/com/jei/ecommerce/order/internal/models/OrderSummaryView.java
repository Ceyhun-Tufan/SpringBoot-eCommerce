package com.jei.ecommerce.order.internal.models;

import java.time.Instant;
import java.util.UUID;

public record OrderSummaryView(
    UUID id,
    OrderStatus status,
    long subtotalMinor,
    long totalMinor,
    String currency,
    Instant createdAt) {

  public static OrderSummaryView from(Order order) {
    return new OrderSummaryView(
        order.getId(),
        order.getStatus(),
        order.getSubtotalMinor(),
        order.getTotalMinor(),
        order.getCurrency(),
        order.getCreatedAt());
  }
}
