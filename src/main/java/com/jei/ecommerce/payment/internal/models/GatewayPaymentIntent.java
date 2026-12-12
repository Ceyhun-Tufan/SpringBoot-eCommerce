package com.jei.ecommerce.payment.internal.models;

public record GatewayPaymentIntent(
    String provider, String providerPaymentId, String clientSecret) {}
