package com.jei.ecommerce.catalog.internal.models;

import java.util.Map;
import java.util.UUID;

public record SkuView(
    UUID id,
    String skuCode,
    long priceMinor,
    String currency,
    Map<String, String> attributes,
    boolean active) {

  public SkuView {
    attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
  }

  public static SkuView from(Sku sku) {
    return new SkuView(
        sku.getId(),
        sku.getSkuCode(),
        sku.getPriceMinor(),
        sku.getCurrency(),
        sku.getAttributes(),
        sku.isActive());
  }
}
