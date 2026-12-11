package com.jei.ecommerce.catalog.api;

import java.util.UUID;

public record SkuCreatedEvent(UUID skuId, UUID productId, String skuCode) {}
