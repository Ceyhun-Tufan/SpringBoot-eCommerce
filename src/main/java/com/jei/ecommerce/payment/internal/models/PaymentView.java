package com.jei.ecommerce.payment.internal.models;

import java.time.Instant;
import java.util.UUID;

public record PaymentView(
    UUID id,
    UUID orderId,
    String provider,
    String providerPaymentId,
    String clientSecret,
    long amountMinor,
    String currency,
    PaymentStatus status,
    String failureReason,
    Instant createdAt,
    Instant updatedAt) {

  public static PaymentView from(Payment payment) {
    return new PaymentView(
        payment.getId(),
        payment.getOrderId(),
        payment.getProvider(),
        payment.getProviderPaymentId(),
        payment.getClientSecret(),
        payment.getAmountMinor(),
        payment.getCurrency(),
        payment.getStatus(),
        payment.getFailureReason(),
        payment.getCreatedAt(),
        payment.getUpdatedAt());
  }
}
