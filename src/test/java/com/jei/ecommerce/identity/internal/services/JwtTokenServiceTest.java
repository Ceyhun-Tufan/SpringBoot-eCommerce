package com.jei.ecommerce.identity.internal.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jei.ecommerce.identity.internal.config.JwtProperties;
import com.jei.ecommerce.identity.internal.config.SecurityConfig;
import com.jei.ecommerce.identity.internal.exceptions.InvalidTokenException;
import com.jei.ecommerce.identity.internal.models.User;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtTokenServiceTest {

  private static final JwtProperties PROPERTIES =
      new JwtProperties(
          "ecommerce-test",
          "unit-test-secret-key-must-be-at-least-32-bytes-long",
          Duration.ofMinutes(15),
          Duration.ofDays(7));

  private final SecurityConfig securityConfig = new SecurityConfig();

  @Test
  void issuesAndParsesValidAccessToken() {
    Clock clock = Clock.systemUTC();
    JwtTokenService service =
        new JwtTokenService(
            securityConfig.jwtEncoder(PROPERTIES),
            securityConfig.jwtDecoder(PROPERTIES),
            PROPERTIES,
            clock);
    User user = User.registerCustomer("Alice@Example.com", "hashed", "Alice Smith");

    JwtTokenService.IssuedAccessToken issued = service.issueAccessToken(user);
    AuthPrincipal principal = service.parseAccessToken(issued.token());

    assertThat(principal.userId()).isEqualTo(user.getId());
    assertThat(principal.email()).isEqualTo("alice@example.com");
    assertThat(principal.role()).isEqualTo("CUSTOMER");
    assertThat(principal.tokenId()).isEqualTo(issued.tokenId());
    assertThat(principal.tokenExpiresAt()).isAfter(Instant.now().minusSeconds(5));
  }

  @Test
  void rejectsExpiredAndTamperedAccessTokens() {
    Clock expiredClock = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
    JwtTokenService service =
        new JwtTokenService(
            securityConfig.jwtEncoder(PROPERTIES),
            securityConfig.jwtDecoder(PROPERTIES),
            PROPERTIES,
            expiredClock);
    User user = User.registerCustomer("bob@example.com", "hashed", "Bob");

    String expiredToken = service.issueAccessToken(user).token();

    assertThatThrownBy(() -> service.parseAccessToken(expiredToken))
        .isInstanceOf(InvalidTokenException.class);
    assertThatThrownBy(() -> service.parseAccessToken("not.a.jwt"))
        .isInstanceOf(InvalidTokenException.class);
  }

  @Test
  void formatsParsesAndHashesRefreshTokens() {
    JwtTokenService service =
        new JwtTokenService(
            securityConfig.jwtEncoder(PROPERTIES),
            securityConfig.jwtDecoder(PROPERTIES),
            PROPERTIES,
            Clock.systemUTC());
    UUID familyId = UUID.randomUUID();
    String secret = service.generateRefreshSecret();
    String formatted = service.formatRefreshToken(familyId, secret);

    JwtTokenService.ParsedRefreshToken parsed = service.parseRefreshToken(formatted);
    String hash = service.hashRefreshSecret(secret);

    assertThat(parsed.familyId()).isEqualTo(familyId);
    assertThat(parsed.secret()).isEqualTo(secret);
    assertThat(hash).hasSize(64).isNotEqualTo(secret);
    assertThat(service.hashRefreshSecret(secret)).isEqualTo(hash);

    assertThatThrownBy(() -> service.parseRefreshToken("invalid-no-dot"))
        .isInstanceOf(InvalidTokenException.class);
    assertThatThrownBy(() -> service.parseRefreshToken("not-a-uuid.secret"))
        .isInstanceOf(InvalidTokenException.class);
  }
}
