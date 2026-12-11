package com.jei.ecommerce.identity.internal.services;

import com.jei.ecommerce.identity.internal.config.JwtProperties;
import com.jei.ecommerce.identity.internal.exceptions.InvalidTokenException;
import com.jei.ecommerce.identity.internal.models.User;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {

  private static final SecureRandom SECURE_RANDOM = new SecureRandom();
  private static final int REFRESH_SECRET_BYTES = 32;

  private final JwtEncoder jwtEncoder;
  private final JwtDecoder jwtDecoder;
  private final JwtProperties jwtProperties;
  private final Clock clock;

  public JwtTokenService(
      JwtEncoder jwtEncoder, JwtDecoder jwtDecoder, JwtProperties jwtProperties, Clock clock) {
    this.jwtEncoder = jwtEncoder;
    this.jwtDecoder = jwtDecoder;
    this.jwtProperties = jwtProperties;
    this.clock = clock;
  }

  public IssuedAccessToken issueAccessToken(User user) {
    Instant now = Instant.now(clock);
    Instant expiresAt = now.plus(jwtProperties.accessTokenTtl());
    String tokenId = UUID.randomUUID().toString();

    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(jwtProperties.issuer())
            .subject(user.getId().toString())
            .id(tokenId)
            .issuedAt(now)
            .expiresAt(expiresAt)
            .claim("email", user.getEmail())
            .claim("role", user.getRole().name())
            .build();

    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    String tokenValue = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    return new IssuedAccessToken(tokenValue, tokenId, expiresAt);
  }

  public AuthPrincipal parseAccessToken(String rawToken) {
    try {
      Jwt jwt = jwtDecoder.decode(rawToken);
      String subject = jwt.getSubject();
      String email = jwt.getClaimAsString("email");
      String role = jwt.getClaimAsString("role");
      String tokenId = jwt.getId();
      Instant expiresAt = jwt.getExpiresAt();

      if (subject == null || email == null || role == null || tokenId == null || expiresAt == null) {
        throw new InvalidTokenException("Access token is missing required claims");
      }

      return new AuthPrincipal(UUID.fromString(subject), email, role, tokenId, expiresAt);
    } catch (JwtException | IllegalArgumentException ex) {
      throw new InvalidTokenException("Invalid or expired access token");
    }
  }

  public String generateRefreshSecret() {
    byte[] bytes = new byte[REFRESH_SECRET_BYTES];
    SECURE_RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  public String formatRefreshToken(UUID familyId, String secret) {
    return familyId + "." + secret;
  }

  public ParsedRefreshToken parseRefreshToken(String rawRefreshToken) {
    if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
      throw new InvalidTokenException("Refresh token is required");
    }
    int separator = rawRefreshToken.indexOf('.');
    if (separator <= 0 || separator == rawRefreshToken.length() - 1) {
      throw new InvalidTokenException("Malformed refresh token");
    }
    String familyPart = rawRefreshToken.substring(0, separator);
    String secretPart = rawRefreshToken.substring(separator + 1);
    if (secretPart.contains(".") || secretPart.isBlank()) {
      throw new InvalidTokenException("Malformed refresh token");
    }
    try {
      return new ParsedRefreshToken(UUID.fromString(familyPart), secretPart);
    } catch (IllegalArgumentException ex) {
      throw new InvalidTokenException("Malformed refresh token");
    }
  }

  public String hashRefreshSecret(String secret) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hashed = digest.digest(secret.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hashed);
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
    }
  }

  public record IssuedAccessToken(String token, String tokenId, Instant expiresAt) {}

  public record ParsedRefreshToken(UUID familyId, String secret) {}
}
