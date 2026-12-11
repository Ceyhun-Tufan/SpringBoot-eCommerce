package com.jei.ecommerce.catalog.api;

import com.jei.ecommerce.shared.models.Money;
import java.util.Map;
import java.util.UUID;

public record SkuSnapshot(
    UUID skuId,
    UUID productId,
    String productSlug,
    String productName,
    String skuCode,
    Money price,
    Map<String, String> attributes,
    boolean purchasable) {

  public SkuSnapshot {
    attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
  }
}
