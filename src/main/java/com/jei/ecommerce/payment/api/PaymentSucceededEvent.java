package com.jei.ecommerce.payment.api;

import java.time.Instant;
import java.util.UUID;

public record PaymentSucceededEvent(
    UUID paymentId,
    UUID orderId,
    String providerPaymentId,
    long amountMinor,
    String currency,
    Instant occurredAt) {}
