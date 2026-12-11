package com.jei.ecommerce.identity.internal.web;

import com.jei.ecommerce.identity.api.UserSummary;
import java.time.Instant;
import java.util.UUID;

public record UserProfileResponse(
    UUID id, String email, String fullName, String role, Instant createdAt) {

  public static UserProfileResponse from(UserSummary summary) {
    return new UserProfileResponse(
        summary.id(), summary.email(), summary.fullName(), summary.role(), summary.createdAt());
  }
}
