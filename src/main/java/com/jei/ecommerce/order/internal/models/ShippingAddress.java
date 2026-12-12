package com.jei.ecommerce.order.internal.models;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

/** Immutable shipping destination snapshotted onto an order at checkout time. */
public record ShippingAddress(
    @NotBlank(message = "recipientName is required")
        @Size(max = 120, message = "recipientName must not exceed 120 characters")
        String recipientName,
    @NotBlank(message = "line1 is required")
        @Size(max = 200, message = "line1 must not exceed 200 characters")
        String line1,
    @Size(max = 200, message = "line2 must not exceed 200 characters") String line2,
    @NotBlank(message = "city is required")
        @Size(max = 100, message = "city must not exceed 100 characters")
        String city,
    @Size(max = 100, message = "state must not exceed 100 characters") String state,
    @NotBlank(message = "postalCode is required")
        @Size(max = 32, message = "postalCode must not exceed 32 characters")
        String postalCode,
    @NotBlank(message = "countryCode is required")
        @Pattern(regexp = "^[A-Za-z]{2}$", message = "countryCode must be a 2-letter ISO code")
        String countryCode) {

  public ShippingAddress {
    recipientName = trimOrNull(recipientName);
    line1 = trimOrNull(line1);
    line2 = trimToNull(line2);
    city = trimOrNull(city);
    state = trimToNull(state);
    postalCode = trimOrNull(postalCode);
    countryCode = countryCode == null ? null : countryCode.trim().toUpperCase(Locale.ROOT);
  }

  private static String trimOrNull(String value) {
    return value == null ? null : value.trim();
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }
}
