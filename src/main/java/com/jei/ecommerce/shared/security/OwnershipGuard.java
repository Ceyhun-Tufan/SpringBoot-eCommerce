package com.jei.ecommerce.shared.security;

import com.jei.ecommerce.shared.exceptions.ForbiddenOperationException;
import java.util.UUID;

/** Shared object-level authorization (BOLA) helper used across bounded contexts. */
public final class OwnershipGuard {

  private OwnershipGuard() {}

  public static void requireOwnerOrAdmin(AuthPrincipal principal, UUID resourceOwnerId) {
    if (principal == null || !principal.isOwnerOrAdmin(resourceOwnerId)) {
      throw new ForbiddenOperationException("You are not authorized to access this resource");
    }
  }
}
