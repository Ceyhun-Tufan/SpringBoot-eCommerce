package com.jei.ecommerce.catalog.internal.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateCategoryRequest(
    @NotBlank(message = "Category name is required")
        @Size(min = 2, max = 120, message = "Category name must be between 2 and 120 characters")
        String name,
    @NotBlank(message = "Category slug is required")
        @Size(min = 2, max = 120, message = "Category slug must be between 2 and 120 characters")
        String slug,
    UUID parentId) {}
