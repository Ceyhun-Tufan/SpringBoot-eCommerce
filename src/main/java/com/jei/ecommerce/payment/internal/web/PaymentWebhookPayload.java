package com.jei.ecommerce.payment.internal.web;

public record PaymentWebhookPayload(
    String eventId, String providerPaymentId, String eventType, String failureReason) {}
