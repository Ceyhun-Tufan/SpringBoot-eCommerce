package com.jei.ecommerce.catalog.internal.models;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProductDetailView(
    UUID id,
    UUID categoryId,
    String slug,
    String name,
    String description,
    String status,
    Instant createdAt,
    List<SkuView> skus) {

  public ProductDetailView {
    skus = skus == null ? List.of() : List.copyOf(skus);
  }
}
