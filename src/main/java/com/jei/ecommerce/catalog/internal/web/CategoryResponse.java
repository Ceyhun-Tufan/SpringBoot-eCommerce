package com.jei.ecommerce.catalog.internal.web;

import com.jei.ecommerce.catalog.internal.models.Category;
import java.util.UUID;

public record CategoryResponse(UUID id, UUID parentId, String slug, String name) {

  public static CategoryResponse from(Category category) {
    return new CategoryResponse(
        category.getId(), category.getParentId(), category.getSlug(), category.getName());
  }
}
