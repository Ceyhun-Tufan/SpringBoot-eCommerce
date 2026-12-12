package com.jei.ecommerce.order.api;

import java.time.Instant;
import java.util.UUID;

public record OrderPlacedEvent(
    UUID orderId, UUID userId, long totalMinor, String currency, Instant placedAt) {}
