package com.jei.ecommerce.inventory.api;

import java.time.Instant;
import java.util.UUID;

public record ReservationExpiredEvent(UUID orderId, Instant expiredAt) {}
