package com.jei.ecommerce.order.internal.models;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderView(
    UUID id,
    UUID userId,
    OrderStatus status,
    long subtotalMinor,
    long totalMinor,
    String currency,
    ShippingAddress shippingAddress,
    String cancellationReason,
    List<OrderItemView> items,
    Instant createdAt,
    Instant updatedAt) {

  public OrderView {
    items = items == null ? List.of() : List.copyOf(items);
  }

  public static OrderView from(Order order) {
    return new OrderView(
        order.getId(),
        order.getUserId(),
        order.getStatus(),
        order.getSubtotalMinor(),
        order.getTotalMinor(),
        order.getCurrency(),
        order.getShippingAddress(),
        order.getCancellationReason(),
        order.getItems().stream().map(OrderItemView::from).toList(),
        order.getCreatedAt(),
        order.getUpdatedAt());
  }
}
