package com.jei.ecommerce.identity.internal.config;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.security.jwt")
public record JwtProperties(
    String issuer, String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {

  public JwtProperties {
    if (issuer == null || issuer.isBlank()) {
      throw new IllegalArgumentException("app.security.jwt.issuer must not be blank");
    }
    if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
      throw new IllegalArgumentException(
          "app.security.jwt.secret must be at least 32 bytes for HS256");
    }
    if (accessTokenTtl == null || accessTokenTtl.isNegative() || accessTokenTtl.isZero()) {
      throw new IllegalArgumentException("app.security.jwt.access-token-ttl must be positive");
    }
    if (refreshTokenTtl == null || refreshTokenTtl.isNegative() || refreshTokenTtl.isZero()) {
      throw new IllegalArgumentException("app.security.jwt.refresh-token-ttl must be positive");
    }
  }
}
