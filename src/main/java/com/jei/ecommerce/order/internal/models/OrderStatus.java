package com.jei.ecommerce.order.internal.models;

import java.util.EnumSet;
import java.util.Set;

/** Strict order lifecycle state machine guarding all status transitions. */
public enum OrderStatus {
  PENDING_PAYMENT,
  PAID,
  FULFILLED,
  CANCELLED,
  REFUNDED;

  public boolean canTransitionTo(OrderStatus target) {
    if (target == null) {
      return false;
    }
    return allowedNextStates().contains(target);
  }

  public Set<OrderStatus> allowedNextStates() {
    return switch (this) {
      case PENDING_PAYMENT -> EnumSet.of(PAID, CANCELLED);
      case PAID -> EnumSet.of(FULFILLED, REFUNDED);
      case FULFILLED -> EnumSet.of(REFUNDED);
      case CANCELLED, REFUNDED -> EnumSet.noneOf(OrderStatus.class);
    };
  }
}
