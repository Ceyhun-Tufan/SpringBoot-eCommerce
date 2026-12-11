package com.jei.ecommerce.identity.internal.web;

import com.jei.ecommerce.identity.internal.services.AuthService;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Registration, login, token rotation, and logout")
public class AuthController {

  private final AuthService authService;

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Register a new customer account")
  public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
    return AuthResponse.from(
        authService.register(request.email(), request.password(), request.fullName()));
  }

  @PostMapping("/login")
  @Operation(summary = "Authenticate with email and password")
  public AuthResponse login(@Valid @RequestBody LoginRequest request) {
    return AuthResponse.from(authService.login(request.email(), request.password()));
  }

  @PostMapping("/refresh")
  @Operation(summary = "Rotate a refresh token and obtain a new access token")
  public AuthResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
    return AuthResponse.from(authService.refresh(request.refreshToken()));
  }

  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Revoke current access token and refresh token family")
  public void logout(
      @AuthenticationPrincipal AuthPrincipal principal,
      @RequestBody(required = false) LogoutRequest request) {
    String refreshToken = request != null ? request.refreshToken() : null;
    authService.logout(principal, refreshToken);
  }
}
