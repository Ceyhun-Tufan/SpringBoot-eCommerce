package com.jei.ecommerce.order.api;

import java.time.Instant;
import java.util.UUID;

public record OrderSummary(
    UUID orderId, UUID userId, String status, long totalMinor, String currency, Instant createdAt) {}
