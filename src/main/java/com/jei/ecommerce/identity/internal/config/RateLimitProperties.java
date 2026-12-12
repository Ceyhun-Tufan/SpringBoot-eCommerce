package com.jei.ecommerce.identity.internal.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.security.rate-limit")
public record RateLimitProperties(
    boolean enabled,
    int authMaxRequests,
    Duration authWindow,
    int checkoutMaxRequests,
    Duration checkoutWindow,
    boolean trustForwardedFor) {

  public RateLimitProperties {
    if (authMaxRequests <= 0) {
      throw new IllegalArgumentException("app.security.rate-limit.auth-max-requests must be > 0");
    }
    if (authWindow == null || authWindow.isNegative() || authWindow.isZero()) {
      throw new IllegalArgumentException("app.security.rate-limit.auth-window must be positive");
    }
    if (checkoutMaxRequests <= 0) {
      checkoutMaxRequests = 15;
    }
    if (checkoutWindow == null || checkoutWindow.isNegative() || checkoutWindow.isZero()) {
      checkoutWindow = Duration.ofMinutes(1);
    }
  }
}
