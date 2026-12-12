package com.jei.ecommerce.identity.internal.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jei.ecommerce.identity.internal.config.JwtProperties;
import com.jei.ecommerce.identity.internal.config.SecurityConfig;
import com.jei.ecommerce.identity.internal.exceptions.InvalidCredentialsException;
import com.jei.ecommerce.identity.internal.exceptions.TokenReuseDetectedException;
import com.jei.ecommerce.identity.internal.models.User;
import com.jei.ecommerce.identity.internal.repositories.RedisTokenRepository;
import com.jei.ecommerce.identity.internal.repositories.RedisTokenRepository.RotationResult;
import com.jei.ecommerce.identity.internal.repositories.UserRepository;
import com.jei.ecommerce.shared.exceptions.ConflictException;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

  private static final JwtProperties PROPERTIES =
      new JwtProperties(
          "ecommerce-test",
          "unit-test-secret-key-must-be-at-least-32-bytes-long",
          Duration.ofMinutes(15),
          Duration.ofDays(7));

  @Mock private UserRepository userRepository;
  @Mock private RedisTokenRepository redisTokenRepository;
  @Mock private PasswordEncoder passwordEncoder;

  private JwtTokenService jwtTokenService;
  private AuthService authService;
  private final Clock clock = Clock.fixed(Instant.parse("2026-12-12T00:00:00Z"), ZoneOffset.UTC);

  @BeforeEach
  void setUp() {
    SecurityConfig securityConfig = new SecurityConfig();
    jwtTokenService =
        new JwtTokenService(
            securityConfig.jwtEncoder(PROPERTIES),
            securityConfig.jwtDecoder(PROPERTIES),
            PROPERTIES,
            clock);
    authService =
        new AuthService(
            userRepository,
            redisTokenRepository,
            jwtTokenService,
            passwordEncoder,
            PROPERTIES,
            clock);
  }

  @Test
  void registerCreatesCustomerAndPersistsRefreshFamily() {
    when(userRepository.existsByEmailIgnoreCase("jane@example.com")).thenReturn(false);
    when(passwordEncoder.encode("SecretPass123!")).thenReturn("argon2-hash");
    when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    AuthService.AuthResult result =
        authService.register("  Jane@Example.com ", "SecretPass123!", "Jane Doe");

    assertThat(result.accessToken()).isNotBlank();
    assertThat(result.refreshToken()).contains(".");
    assertThat(result.user().email()).isEqualTo("jane@example.com");
    assertThat(result.user().role()).isEqualTo("CUSTOMER");
    verify(redisTokenRepository).saveFamily(any(), eq(PROPERTIES.refreshTokenTtl()));
  }

  @Test
  void registerRejectsDuplicateEmailWithConflict() {
    when(userRepository.existsByEmailIgnoreCase("jane@example.com")).thenReturn(true);

    assertThatThrownBy(() -> authService.register("jane@example.com", "SecretPass123!", "Jane"))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void loginRejectsWrongPasswordOrUnknownEmailWithUniformError() {
    when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
    when(passwordEncoder.encode(any())).thenReturn("dummy-hash");
    when(passwordEncoder.matches("WrongPass123!", "dummy-hash")).thenReturn(false);

    assertThatThrownBy(() -> authService.login("missing@example.com", "WrongPass123!"))
        .isInstanceOf(InvalidCredentialsException.class);

    User existing = User.registerCustomer("jane@example.com", "real-hash", "Jane");
    when(userRepository.findByEmailIgnoreCase("jane@example.com")).thenReturn(Optional.of(existing));
    when(passwordEncoder.matches("WrongPass123!", "real-hash")).thenReturn(false);

    assertThatThrownBy(() -> authService.login("jane@example.com", "WrongPass123!"))
        .isInstanceOf(InvalidCredentialsException.class);
  }

  @Test
  void refreshDetectsStolenTokenReuse() {
    UUID familyId = UUID.randomUUID();
    String secret = jwtTokenService.generateRefreshSecret();
    String rawToken = jwtTokenService.formatRefreshToken(familyId, secret);
    String expectedHash = jwtTokenService.hashRefreshSecret(secret);

    when(redisTokenRepository.rotateFamily(
            eq(familyId), eq(expectedHash), any(), eq(PROPERTIES.refreshTokenTtl())))
        .thenReturn(RotationResult.reuseDetected());

    assertThatThrownBy(() -> authService.refresh(rawToken))
        .isInstanceOf(TokenReuseDetectedException.class);
  }

  @Test
  void refreshRotatesTokenAndIssuesNewSession() {
    User user = User.registerCustomer("jane@example.com", "real-hash", "Jane");
    UUID familyId = UUID.randomUUID();
    String secret = jwtTokenService.generateRefreshSecret();
    String rawToken = jwtTokenService.formatRefreshToken(familyId, secret);
    String expectedHash = jwtTokenService.hashRefreshSecret(secret);

    when(redisTokenRepository.rotateFamily(
            eq(familyId), eq(expectedHash), any(), eq(PROPERTIES.refreshTokenTtl())))
        .thenReturn(RotationResult.rotated(user.getId()));
    when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

    AuthService.AuthResult result = authService.refresh(rawToken);

    assertThat(result.accessToken()).isNotBlank();
    assertThat(result.refreshToken()).startsWith(familyId + ".").isNotEqualTo(rawToken);
  }

  @Test
  void logoutRevokesAccessTokenAndRefreshFamily() {
    UUID familyId = UUID.randomUUID();
    String rawRefresh = jwtTokenService.formatRefreshToken(familyId, "secret-value");
    AuthPrincipal principal =
        new AuthPrincipal(
            UUID.randomUUID(),
            "jane@example.com",
            "CUSTOMER",
            "jti-123",
            Instant.now(clock).plusSeconds(300));

    authService.logout(principal, rawRefresh);

    verify(redisTokenRepository).revokeAccessToken("jti-123", Duration.ofSeconds(300));
    verify(redisTokenRepository)
        .revokeFamilyIfAuthorized(
            familyId, jwtTokenService.hashRefreshSecret("secret-value"), principal.userId());
  }
}
