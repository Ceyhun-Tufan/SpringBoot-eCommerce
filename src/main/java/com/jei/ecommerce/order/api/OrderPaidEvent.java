package com.jei.ecommerce.order.api;

import java.time.Instant;
import java.util.UUID;

public record OrderPaidEvent(
    UUID orderId, UUID userId, long totalMinor, String currency, Instant paidAt) {}
