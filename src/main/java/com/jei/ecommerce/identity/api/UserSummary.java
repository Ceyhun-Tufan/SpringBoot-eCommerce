package com.jei.ecommerce.identity.api;

import java.time.Instant;
import java.util.UUID;

public record UserSummary(
    UUID id, String email, String fullName, String role, Instant createdAt) {}
