package com.jei.ecommerce.identity.api;

import java.util.Optional;
import java.util.UUID;

public interface IdentityQueryPort {

  Optional<UserSummary> findById(UUID userId);
}
