package com.jei.ecommerce.cart.internal.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record SetCartItemRequest(
    @NotNull(message = "quantity is required")
        @Min(value = 0, message = "quantity must be zero or positive")
        Integer quantity) {}
