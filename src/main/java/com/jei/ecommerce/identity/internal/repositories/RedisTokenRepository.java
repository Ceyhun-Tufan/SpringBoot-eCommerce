package com.jei.ecommerce.identity.internal.repositories;

import com.jei.ecommerce.identity.internal.models.RefreshTokenFamily;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

/**
 * Redis-backed repository for refresh token families (with atomic Lua rotation & reuse detection)
 * and revoked access-token JTIs.
 */
@Repository
@RequiredArgsConstructor
public class RedisTokenRepository {

  private static final String FAMILY_KEY_PREFIX = "auth:rt:family:";
  private static final String REVOKED_JTI_PREFIX = "auth:revoked:";

  private static final DefaultRedisScript<String> ROTATE_FAMILY_SCRIPT =
      new DefaultRedisScript<>(
          """
          local storedHash = redis.call('HGET', KEYS[1], 'tokenHash')
          if not storedHash then
            return 'NOT_FOUND'
          end
          if storedHash ~= ARGV[1] then
            redis.call('DEL', KEYS[1])
            return 'REUSE_DETECTED'
          end
          local userId = redis.call('HGET', KEYS[1], 'userId')
          redis.call('HSET', KEYS[1], 'tokenHash', ARGV[2])
          redis.call('EXPIRE', KEYS[1], tonumber(ARGV[3]))
          return 'OK:' .. userId
          """,
          String.class);

  private static final DefaultRedisScript<Long> REVOKE_IF_AUTHORIZED_SCRIPT =
      new DefaultRedisScript<>(
          """
          local storedHash = redis.call('HGET', KEYS[1], 'tokenHash')
          if not storedHash then
            return 0
          end
          local storedUserId = redis.call('HGET', KEYS[1], 'userId')
          if storedHash == ARGV[1] or (ARGV[2] ~= '' and storedUserId == ARGV[2]) then
            return redis.call('DEL', KEYS[1])
          end
          return 0
          """,
          Long.class);

  private final StringRedisTemplate redisTemplate;

  public void saveFamily(RefreshTokenFamily family, Duration ttl) {
    String key = familyKey(family.familyId());
    redisTemplate
        .opsForHash()
        .putAll(
            key,
            Map.of(
                "userId", family.userId().toString(),
                "tokenHash", family.activeTokenHash()));
    redisTemplate.expire(key, ttl);
  }

  public RotationResult rotateFamily(
      UUID familyId, String expectedTokenHash, String newTokenHash, Duration ttl) {
    String result =
        redisTemplate.execute(
            ROTATE_FAMILY_SCRIPT,
            List.of(familyKey(familyId)),
            expectedTokenHash,
            newTokenHash,
            String.valueOf(ttl.toSeconds()));

    if (result == null || "NOT_FOUND".equals(result)) {
      return RotationResult.notFound();
    }
    if ("REUSE_DETECTED".equals(result)) {
      return RotationResult.reuseDetected();
    }
    if (result.startsWith("OK:")) {
      return RotationResult.rotated(UUID.fromString(result.substring(3)));
    }
    return RotationResult.notFound();
  }

  public void revokeFamily(UUID familyId) {
    redisTemplate.delete(familyKey(familyId));
  }

  public boolean revokeFamilyIfAuthorized(UUID familyId, String expectedTokenHash, UUID ownerUserId) {
    Long deleted =
        redisTemplate.execute(
            REVOKE_IF_AUTHORIZED_SCRIPT,
            List.of(familyKey(familyId)),
            expectedTokenHash == null ? "" : expectedTokenHash,
            ownerUserId == null ? "" : ownerUserId.toString());
    return deleted != null && deleted > 0;
  }

  public void revokeAccessToken(String tokenId, Duration remainingTtl) {
    if (tokenId == null || tokenId.isBlank() || remainingTtl.isNegative() || remainingTtl.isZero()) {
      return;
    }
    redisTemplate.opsForValue().set(revokedKey(tokenId), "1", remainingTtl);
  }

  public boolean isAccessTokenRevoked(String tokenId) {
    if (tokenId == null || tokenId.isBlank()) {
      return false;
    }
    return Boolean.TRUE.equals(redisTemplate.hasKey(revokedKey(tokenId)));
  }

  private static String familyKey(UUID familyId) {
    return FAMILY_KEY_PREFIX + familyId;
  }

  private static String revokedKey(String tokenId) {
    return REVOKED_JTI_PREFIX + tokenId;
  }

  public enum RotationStatus {
    ROTATED,
    NOT_FOUND,
    REUSE_DETECTED
  }

  public record RotationResult(RotationStatus status, UUID userId) {
    public static RotationResult rotated(UUID userId) {
      return new RotationResult(RotationStatus.ROTATED, userId);
    }

    public static RotationResult notFound() {
      return new RotationResult(RotationStatus.NOT_FOUND, null);
    }

    public static RotationResult reuseDetected() {
      return new RotationResult(RotationStatus.REUSE_DETECTED, null);
    }
  }
}
