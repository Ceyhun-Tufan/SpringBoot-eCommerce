package com.jei.ecommerce.payment.internal.models;

import java.util.EnumSet;
import java.util.Set;

public enum PaymentStatus {
  INITIATED,
  SUCCEEDED,
  FAILED,
  REFUNDED;

  public boolean canTransitionTo(PaymentStatus target) {
    if (target == null) {
      return false;
    }
    return allowedNextStates().contains(target);
  }

  public Set<PaymentStatus> allowedNextStates() {
    return switch (this) {
      case INITIATED -> EnumSet.of(SUCCEEDED, FAILED);
      case SUCCEEDED -> EnumSet.of(REFUNDED);
      case FAILED, REFUNDED -> EnumSet.noneOf(PaymentStatus.class);
    };
  }
}
