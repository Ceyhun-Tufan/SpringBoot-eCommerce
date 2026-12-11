package com.jei.ecommerce.identity.internal.models;

import java.util.UUID;

public record RefreshTokenFamily(UUID familyId, UUID userId, String activeTokenHash) {}
