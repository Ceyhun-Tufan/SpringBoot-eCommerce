package com.jei.ecommerce.identity.internal.web;

import com.jei.ecommerce.identity.internal.services.AuthService.AuthResult;

public record AuthResponse(
    String accessToken,
    String refreshToken,
    String tokenType,
    long expiresInSeconds,
    UserProfileResponse user) {

  public static AuthResponse from(AuthResult result) {
    return new AuthResponse(
        result.accessToken(),
        result.refreshToken(),
        "Bearer",
        result.expiresInSeconds(),
        UserProfileResponse.from(result.user()));
  }
}
