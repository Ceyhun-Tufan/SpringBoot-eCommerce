package com.jei.ecommerce.shared.security;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Authenticated caller identity placed into the Spring SecurityContext by the JWT filter. */
public record AuthPrincipal(
    UUID userId, String email, String role, String tokenId, Instant tokenExpiresAt) {

  public static final String ROLE_ADMIN = "ADMIN";
  public static final String ROLE_CUSTOMER = "CUSTOMER";

  public AuthPrincipal {
    Objects.requireNonNull(userId, "userId must not be null");
    Objects.requireNonNull(email, "email must not be null");
    Objects.requireNonNull(role, "role must not be null");
  }

  public boolean isAdmin() {
    return ROLE_ADMIN.equalsIgnoreCase(role);
  }

  public boolean isOwnerOrAdmin(UUID resourceOwnerId) {
    return isAdmin() || (resourceOwnerId != null && userId.equals(resourceOwnerId));
  }
}
