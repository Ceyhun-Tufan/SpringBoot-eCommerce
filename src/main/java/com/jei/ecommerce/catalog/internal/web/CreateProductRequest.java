package com.jei.ecommerce.catalog.internal.web;

import com.jei.ecommerce.catalog.internal.models.ProductStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateProductRequest(
    @NotNull(message = "categoryId is required") UUID categoryId,
    @NotBlank(message = "slug is required")
        @Size(min = 2, max = 160, message = "slug must be between 2 and 160 characters")
        String slug,
    @NotBlank(message = "name is required")
        @Size(min = 2, max = 200, message = "name must be between 2 and 200 characters")
        String name,
    @NotBlank(message = "description is required") String description,
    ProductStatus status) {}
