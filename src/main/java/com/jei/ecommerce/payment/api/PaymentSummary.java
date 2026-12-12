package com.jei.ecommerce.payment.api;

import java.time.Instant;
import java.util.UUID;

public record PaymentSummary(
    UUID paymentId,
    UUID orderId,
    String provider,
    String providerPaymentId,
    long amountMinor,
    String currency,
    String status,
    Instant createdAt) {}
