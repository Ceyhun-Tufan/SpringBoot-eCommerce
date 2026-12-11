package com.jei.ecommerce.catalog.internal.models;

import java.util.List;
import java.util.UUID;

public record CategoryTreeNode(UUID id, String slug, String name, List<CategoryTreeNode> children) {

  public CategoryTreeNode {
    children = children == null ? List.of() : List.copyOf(children);
  }
}
