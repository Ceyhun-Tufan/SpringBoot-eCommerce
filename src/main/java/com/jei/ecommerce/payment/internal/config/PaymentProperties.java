package com.jei.ecommerce.payment.internal.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.payment")
public record PaymentProperties(
    String provider, String webhookSecret, Duration webhookTolerance) {

  public PaymentProperties {
    if (provider == null || provider.isBlank()) {
      provider = "mock";
    }
    if (webhookSecret == null || webhookSecret.length() < 32) {
      throw new IllegalArgumentException(
          "app.payment.webhook-secret must be at least 32 characters long");
    }
    if (webhookTolerance == null || webhookTolerance.isNegative() || webhookTolerance.isZero()) {
      webhookTolerance = Duration.ofMinutes(5);
    }
  }
}
