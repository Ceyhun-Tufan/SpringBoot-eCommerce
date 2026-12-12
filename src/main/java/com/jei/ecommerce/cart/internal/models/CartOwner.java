package com.jei.ecommerce.cart.internal.models;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/** Identifies either an authenticated user's cart or an anonymous guest's cart in Redis. */
public record CartOwner(OwnerType type, String identifier) {

  private static final Pattern SAFE_GUEST_TOKEN = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

  public enum OwnerType {
    USER,
    GUEST
  }

  public CartOwner {
    Objects.requireNonNull(type, "type must not be null");
    Objects.requireNonNull(identifier, "identifier must not be null");
    if (identifier.isBlank()) {
      throw new IllegalArgumentException("cart owner identifier must not be blank");
    }
  }

  public static CartOwner user(UUID userId) {
    Objects.requireNonNull(userId, "userId must not be null");
    return new CartOwner(OwnerType.USER, userId.toString());
  }

  public static CartOwner guest(String guestToken) {
    if (guestToken == null || !SAFE_GUEST_TOKEN.matcher(guestToken.trim()).matches()) {
      throw new IllegalArgumentException(
          "X-Cart-Token must be 16-64 URL-safe alphanumeric characters");
    }
    return new CartOwner(OwnerType.GUEST, guestToken.trim());
  }

  public boolean isUser() {
    return type == OwnerType.USER;
  }
}
