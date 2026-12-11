package com.jei.ecommerce.catalog.internal.web;

import com.jei.ecommerce.catalog.internal.models.ProductDetailView;
import com.jei.ecommerce.catalog.internal.models.ProductSummaryView;
import com.jei.ecommerce.catalog.internal.services.ProductQueryService;
import com.jei.ecommerce.shared.web.CursorPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
@Tag(name = "Catalog", description = "Public product and category browsing")
public class ProductController {

  private final ProductQueryService productQueryService;

  @GetMapping
  @Operation(summary = "Search and filter active products with cursor pagination")
  public CursorPage<ProductSummaryView> searchProducts(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) Long minPrice,
      @RequestParam(required = false) Long maxPrice,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer limit) {
    return productQueryService.searchProducts(q, category, minPrice, maxPrice, cursor, limit);
  }

  @GetMapping("/{slug}")
  @Operation(summary = "Get active product details and purchasable SKUs by slug")
  public ProductDetailView getProduct(@PathVariable String slug) {
    return productQueryService.getActiveProductBySlug(slug);
  }
}
