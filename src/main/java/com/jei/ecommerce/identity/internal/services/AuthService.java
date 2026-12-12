package com.jei.ecommerce.identity.internal.services;

import com.jei.ecommerce.identity.api.UserSummary;
import com.jei.ecommerce.identity.internal.config.JwtProperties;
import com.jei.ecommerce.identity.internal.exceptions.InvalidCredentialsException;
import com.jei.ecommerce.identity.internal.exceptions.InvalidTokenException;
import com.jei.ecommerce.identity.internal.exceptions.TokenReuseDetectedException;
import com.jei.ecommerce.identity.internal.models.RefreshTokenFamily;
import com.jei.ecommerce.identity.internal.models.User;
import com.jei.ecommerce.identity.internal.repositories.RedisTokenRepository;
import com.jei.ecommerce.identity.internal.repositories.RedisTokenRepository.RotationResult;
import com.jei.ecommerce.identity.internal.repositories.RedisTokenRepository.RotationStatus;
import com.jei.ecommerce.identity.internal.repositories.UserRepository;
import com.jei.ecommerce.identity.internal.services.JwtTokenService.IssuedAccessToken;
import com.jei.ecommerce.identity.internal.services.JwtTokenService.ParsedRefreshToken;
import com.jei.ecommerce.shared.exceptions.ConflictException;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import com.jei.ecommerce.shared.utils.UuidV7Generator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

  private final UserRepository userRepository;
  private final RedisTokenRepository redisTokenRepository;
  private final JwtTokenService jwtTokenService;
  private final PasswordEncoder passwordEncoder;
  private final JwtProperties jwtProperties;
  private final Clock clock;

  // Precomputed Argon2id dummy hash used when a login email does not exist to equalize timing.
  private volatile String dummyPasswordHash;

  @Transactional
  public AuthResult register(String rawEmail, String rawPassword, String fullName) {
    String email = User.normalizeEmail(rawEmail);
    if (userRepository.existsByEmailIgnoreCase(email)) {
      throw new ConflictException("EMAIL_ALREADY_EXISTS", "An account with this email already exists");
    }

    String passwordHash = passwordEncoder.encode(rawPassword);
    User user = User.registerCustomer(email, passwordHash, fullName);

    try {
      user = userRepository.saveAndFlush(user);
    } catch (DataIntegrityViolationException ex) {
      throw new ConflictException("EMAIL_ALREADY_EXISTS", "An account with this email already exists");
    }

    return issueSessionTokens(user);
  }

  @Transactional(readOnly = true)
  public AuthResult login(String rawEmail, String rawPassword) {
    String email = User.normalizeEmail(rawEmail);
    User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
    if (user == null) {
      passwordEncoder.matches(rawPassword, getOrCreateDummyHash());
      throw new InvalidCredentialsException();
    }

    if (!passwordEncoder.matches(rawPassword, user.getPasswordHash()) || !user.isActive()) {
      throw new InvalidCredentialsException();
    }

    return issueSessionTokens(user);
  }

  @Transactional(readOnly = true)
  public AuthResult refresh(String rawRefreshToken) {
    ParsedRefreshToken parsed = jwtTokenService.parseRefreshToken(rawRefreshToken);
    String expectedHash = jwtTokenService.hashRefreshSecret(parsed.secret());

    String nextSecret = jwtTokenService.generateRefreshSecret();
    String nextHash = jwtTokenService.hashRefreshSecret(nextSecret);

    RotationResult rotation =
        redisTokenRepository.rotateFamily(
            parsed.familyId(), expectedHash, nextHash, jwtProperties.refreshTokenTtl());

    if (rotation.status() == RotationStatus.REUSE_DETECTED) {
      throw new TokenReuseDetectedException();
    }
    if (rotation.status() != RotationStatus.ROTATED || rotation.userId() == null) {
      throw new InvalidTokenException("Invalid or expired refresh token");
    }

    User user =
        userRepository
            .findById(rotation.userId())
            .filter(User::isActive)
            .orElseThrow(
                () -> {
                  redisTokenRepository.revokeFamily(parsed.familyId());
                  return new InvalidTokenException("User account is no longer active");
                });

    IssuedAccessToken accessToken = jwtTokenService.issueAccessToken(user);
    String rotatedRefreshToken = jwtTokenService.formatRefreshToken(parsed.familyId(), nextSecret);
    return new AuthResult(
        accessToken.token(),
        rotatedRefreshToken,
        jwtProperties.accessTokenTtl().toSeconds(),
        UserService.toSummary(user));
  }

  public void logout(AuthPrincipal principal, String rawRefreshToken) {
    if (principal != null && principal.tokenId() != null && principal.tokenExpiresAt() != null) {
      Duration remaining = Duration.between(Instant.now(clock), principal.tokenExpiresAt());
      redisTokenRepository.revokeAccessToken(principal.tokenId(), remaining);
    }

    if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
      ParsedRefreshToken parsed = jwtTokenService.parseRefreshToken(rawRefreshToken);
      String expectedHash = jwtTokenService.hashRefreshSecret(parsed.secret());
      UUID ownerId = principal != null ? principal.userId() : null;
      redisTokenRepository.revokeFamilyIfAuthorized(parsed.familyId(), expectedHash, ownerId);
    }
  }

  private AuthResult issueSessionTokens(User user) {
    UUID familyId = UuidV7Generator.next();
    String refreshSecret = jwtTokenService.generateRefreshSecret();
    String refreshHash = jwtTokenService.hashRefreshSecret(refreshSecret);

    redisTokenRepository.saveFamily(
        new RefreshTokenFamily(familyId, user.getId(), refreshHash),
        jwtProperties.refreshTokenTtl());

    IssuedAccessToken accessToken = jwtTokenService.issueAccessToken(user);
    String refreshToken = jwtTokenService.formatRefreshToken(familyId, refreshSecret);
    return new AuthResult(
        accessToken.token(),
        refreshToken,
        jwtProperties.accessTokenTtl().toSeconds(),
        UserService.toSummary(user));
  }

  private String getOrCreateDummyHash() {
    String existing = this.dummyPasswordHash;
    if (existing == null) {
      existing = passwordEncoder.encode("timing-defense-placeholder");
      this.dummyPasswordHash = existing;
    }
    return existing;
  }

  public record AuthResult(
      String accessToken, String refreshToken, long expiresInSeconds, UserSummary user) {}
}
