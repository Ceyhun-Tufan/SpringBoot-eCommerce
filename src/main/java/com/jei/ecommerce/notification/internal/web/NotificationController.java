package com.jei.ecommerce.notification.internal.web;

import com.jei.ecommerce.notification.api.NotificationRecord;
import com.jei.ecommerce.notification.internal.services.NotificationService;
import com.jei.ecommerce.shared.config.OpenApiConfig;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
@Tag(name = "Notifications", description = "Authenticated user's outbound notification history")
public class NotificationController {

  private final NotificationService notificationService;

  @GetMapping
  @Operation(summary = "List outbound notifications sent to the authenticated user")
  public List<NotificationRecord> listMyNotifications(
      @AuthenticationPrincipal AuthPrincipal principal) {
    return notificationService.findByUserId(principal.userId());
  }
}
