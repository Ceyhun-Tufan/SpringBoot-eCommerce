package com.jei.ecommerce.catalog.internal.services;

import com.jei.ecommerce.catalog.internal.config.CatalogCacheConfig;
import com.jei.ecommerce.catalog.internal.models.Category;
import com.jei.ecommerce.catalog.internal.models.CategoryTree;
import com.jei.ecommerce.catalog.internal.models.CategoryTreeNode;
import com.jei.ecommerce.catalog.internal.repositories.CategoryRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CategoryQueryService {

  private final CategoryRepository categoryRepository;

  @Transactional(readOnly = true)
  @Cacheable(cacheNames = CatalogCacheConfig.CATEGORY_TREE_CACHE, key = "'all'", sync = true)
  public CategoryTree getCategoryTree() {
    return buildTree(categoryRepository.findAllByOrderByNameAsc());
  }

  static CategoryTree buildTree(List<Category> categories) {
    Map<UUID, List<Category>> childrenByParent = new LinkedHashMap<>();
    List<Category> roots = new ArrayList<>();

    for (Category category : categories) {
      if (category.getParentId() == null) {
        roots.add(category);
      } else {
        childrenByParent.computeIfAbsent(category.getParentId(), k -> new ArrayList<>()).add(category);
      }
    }

    List<CategoryTreeNode> rootNodes =
        roots.stream().map(root -> toNode(root, childrenByParent)).toList();
    return new CategoryTree(rootNodes);
  }

  private static CategoryTreeNode toNode(
      Category category, Map<UUID, List<Category>> childrenByParent) {
    List<CategoryTreeNode> childNodes =
        childrenByParent.getOrDefault(category.getId(), List.of()).stream()
            .map(child -> toNode(child, childrenByParent))
            .toList();
    return new CategoryTreeNode(category.getId(), category.getSlug(), category.getName(), childNodes);
  }
}
