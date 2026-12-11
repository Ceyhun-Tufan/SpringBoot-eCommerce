package com.jei.ecommerce.shared.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jei.ecommerce.shared.exceptions.ForbiddenOperationException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OwnershipGuardTest {

  @Test
  void allowsResourceOwnerAndAdmin() {
    UUID ownerId = UUID.randomUUID();
    AuthPrincipal owner =
        new AuthPrincipal(ownerId, "owner@example.com", "CUSTOMER", "jti-1", Instant.now());
    AuthPrincipal admin =
        new AuthPrincipal(UUID.randomUUID(), "admin@example.com", "ADMIN", "jti-2", Instant.now());

    assertThatCode(() -> OwnershipGuard.requireOwnerOrAdmin(owner, ownerId))
        .doesNotThrowAnyException();
    assertThatCode(() -> OwnershipGuard.requireOwnerOrAdmin(admin, ownerId))
        .doesNotThrowAnyException();
  }

  @Test
  void rejectsOtherCustomerOrMissingPrincipal() {
    UUID ownerId = UUID.randomUUID();
    AuthPrincipal otherCustomer =
        new AuthPrincipal(
            UUID.randomUUID(), "other@example.com", "CUSTOMER", "jti-3", Instant.now());

    assertThatThrownBy(() -> OwnershipGuard.requireOwnerOrAdmin(otherCustomer, ownerId))
        .isInstanceOf(ForbiddenOperationException.class);
    assertThatThrownBy(() -> OwnershipGuard.requireOwnerOrAdmin(null, ownerId))
        .isInstanceOf(ForbiddenOperationException.class);
  }
}
