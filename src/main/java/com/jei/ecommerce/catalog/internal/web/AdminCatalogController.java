package com.jei.ecommerce.catalog.internal.web;

import com.jei.ecommerce.catalog.internal.models.ProductDetailView;
import com.jei.ecommerce.catalog.internal.models.SkuView;
import com.jei.ecommerce.catalog.internal.services.CatalogAdminService;
import com.jei.ecommerce.shared.config.OpenApiConfig;
import com.jei.ecommerce.shared.models.Money;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
@Tag(name = "Catalog Admin", description = "Admin management of categories, products, and SKUs")
public class AdminCatalogController {

  private final CatalogAdminService catalogAdminService;

  @PostMapping("/categories")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Create a category")
  public CategoryResponse createCategory(@Valid @RequestBody CreateCategoryRequest request) {
    return CategoryResponse.from(
        catalogAdminService.createCategory(request.name(), request.slug(), request.parentId()));
  }

  @PostMapping("/products")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Create a product")
  public ProductDetailView createProduct(@Valid @RequestBody CreateProductRequest request) {
    return catalogAdminService.createProduct(
        request.categoryId(),
        request.slug(),
        request.name(),
        request.description(),
        request.status());
  }

  @PatchMapping("/products/{productId}")
  @Operation(summary = "Update a product")
  public ProductDetailView updateProduct(
      @PathVariable UUID productId, @Valid @RequestBody UpdateProductRequest request) {
    return catalogAdminService.updateProduct(
        productId,
        request.categoryId(),
        request.slug(),
        request.name(),
        request.description(),
        request.status());
  }

  @DeleteMapping("/products/{productId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Archive a product")
  public void archiveProduct(@PathVariable UUID productId) {
    catalogAdminService.archiveProduct(productId);
  }

  @PostMapping("/products/{productId}/skus")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Add a SKU to a product")
  public SkuView addSku(
      @PathVariable UUID productId, @Valid @RequestBody CreateSkuRequest request) {
    Money price = Money.ofMinor(request.priceMinor(), request.currency());
    boolean active = request.active() == null || request.active();
    return catalogAdminService.addSku(
        productId, request.skuCode(), price, request.attributes(), active);
  }

  @PatchMapping("/products/{productId}/skus/{skuId}")
  @Operation(summary = "Update a SKU's price, attributes, or active flag")
  public SkuView updateSku(
      @PathVariable UUID productId,
      @PathVariable UUID skuId,
      @Valid @RequestBody UpdateSkuRequest request) {
    Money newPrice = null;
    if (request.priceMinor() != null || request.currency() != null) {
      if (request.priceMinor() == null || request.currency() == null) {
        throw new IllegalArgumentException(
            "Both priceMinor and currency must be provided together when updating price");
      }
      newPrice = Money.ofMinor(request.priceMinor(), request.currency());
    }
    return catalogAdminService.updateSku(
        productId, skuId, newPrice, request.attributes(), request.active());
  }
}
