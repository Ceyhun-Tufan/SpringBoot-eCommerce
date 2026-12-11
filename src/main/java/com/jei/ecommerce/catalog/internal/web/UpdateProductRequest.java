package com.jei.ecommerce.catalog.internal.web;

import com.jei.ecommerce.catalog.internal.models.ProductStatus;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record UpdateProductRequest(
    UUID categoryId,
    @Size(min = 2, max = 160, message = "slug must be between 2 and 160 characters") String slug,
    @Size(min = 2, max = 200, message = "name must be between 2 and 200 characters") String name,
    String description,
    ProductStatus status) {}
