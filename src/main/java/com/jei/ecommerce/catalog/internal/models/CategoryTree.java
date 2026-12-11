package com.jei.ecommerce.catalog.internal.models;

import java.util.List;

public record CategoryTree(List<CategoryTreeNode> categories) {

  public CategoryTree {
    categories = categories == null ? List.of() : List.copyOf(categories);
  }
}
