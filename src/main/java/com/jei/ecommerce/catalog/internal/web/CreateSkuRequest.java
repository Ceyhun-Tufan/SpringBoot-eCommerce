package com.jei.ecommerce.catalog.internal.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;

public record CreateSkuRequest(
    @NotBlank(message = "skuCode is required")
        @Size(min = 2, max = 64, message = "skuCode must be between 2 and 64 characters")
        String skuCode,
    @NotNull(message = "priceMinor is required")
        @Min(value = 0, message = "priceMinor must not be negative")
        Long priceMinor,
    @NotBlank(message = "currency is required")
        @Pattern(regexp = "^[A-Za-z]{3}$", message = "currency must be a 3-letter ISO-4217 code")
        String currency,
    Map<String, String> attributes,
    Boolean active) {}
