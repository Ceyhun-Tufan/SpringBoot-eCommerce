package com.jei.ecommerce.identity.internal.web;

import com.jei.ecommerce.identity.internal.services.UserService;
import com.jei.ecommerce.shared.config.OpenApiConfig;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
@Tag(name = "Users", description = "Authenticated user profile operations")
public class UserController {

  private final UserService userService;

  @GetMapping("/me")
  @Operation(summary = "Get the currently authenticated user's profile")
  public UserProfileResponse getCurrentUser(@AuthenticationPrincipal AuthPrincipal principal) {
    return UserProfileResponse.from(userService.getRequiredUser(principal.userId()));
  }

  @PatchMapping("/me")
  @Operation(summary = "Update the currently authenticated user's profile")
  public UserProfileResponse updateCurrentUser(
      @AuthenticationPrincipal AuthPrincipal principal,
      @Valid @RequestBody UpdateProfileRequest request) {
    return UserProfileResponse.from(
        userService.updateProfile(principal.userId(), request.fullName()));
  }
}
