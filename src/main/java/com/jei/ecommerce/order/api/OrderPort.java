package com.jei.ecommerce.order.api;

import java.util.Optional;
import java.util.UUID;

public interface OrderPort {

  Optional<OrderSummary> findOrderSummary(UUID orderId);

  void markOrderPaid(UUID orderId);

  void markOrderCancelled(UUID orderId, String reason);
}
