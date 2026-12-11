package com.jei.ecommerce.catalog.internal.web;

import com.jei.ecommerce.catalog.internal.models.CategoryTree;
import com.jei.ecommerce.catalog.internal.services.CategoryQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
@Tag(name = "Catalog", description = "Public product and category browsing")
public class CategoryController {

  private final CategoryQueryService categoryQueryService;

  @GetMapping
  @Operation(summary = "Get the hierarchical category tree")
  public CategoryTree listCategories() {
    return categoryQueryService.getCategoryTree();
  }
}
