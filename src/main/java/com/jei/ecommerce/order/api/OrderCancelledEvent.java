package com.jei.ecommerce.order.api;

import java.time.Instant;
import java.util.UUID;

public record OrderCancelledEvent(
    UUID orderId, UUID userId, String reason, Instant cancelledAt) {}
