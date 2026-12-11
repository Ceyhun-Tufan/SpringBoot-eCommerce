package com.jei.ecommerce.catalog.internal.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.Map;

public record UpdateSkuRequest(
    @Min(value = 0, message = "priceMinor must not be negative") Long priceMinor,
    @Pattern(regexp = "^[A-Za-z]{3}$", message = "currency must be a 3-letter ISO-4217 code")
        String currency,
    Map<String, String> attributes,
    Boolean active) {}
