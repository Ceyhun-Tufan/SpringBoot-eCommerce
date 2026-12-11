package com.jei.ecommerce.catalog.internal.models;

import java.time.Instant;
import java.util.UUID;

public record ProductSummaryView(
    UUID id,
    UUID categoryId,
    String slug,
    String name,
    Long minPriceMinor,
    Long maxPriceMinor,
    String currency,
    int activeSkuCount,
    Instant createdAt) {}
