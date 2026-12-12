package com.jei.ecommerce.cart.internal.web;

import jakarta.validation.constraints.NotBlank;

public record MergeCartRequest(
    @NotBlank(message = "guestToken is required") String guestToken) {}
