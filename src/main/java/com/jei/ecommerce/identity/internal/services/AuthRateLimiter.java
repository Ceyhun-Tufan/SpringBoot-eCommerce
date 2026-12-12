package com.jei.ecommerce.identity.internal.services;

import com.jei.ecommerce.identity.internal.config.RateLimitProperties;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/** Atomic Redis Lua rate limiter protecting authentication endpoints from brute-force attacks. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthRateLimiter {

  private static final String AUTH_KEY_PREFIX = "rl:auth:";
  private static final String CHECKOUT_KEY_PREFIX = "rl:checkout:";

  private static final DefaultRedisScript<String> FIXED_WINDOW_SCRIPT =
      new DefaultRedisScript<>(
          """
          local current = redis.call('INCR', KEYS[1])
          if current == 1 then
            redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
          end
          local ttl = redis.call('TTL', KEYS[1])
          if ttl < 0 then
            ttl = tonumber(ARGV[1])
          end
          return tostring(current) .. ':' .. tostring(ttl)
          """,
          String.class);

  private final StringRedisTemplate redisTemplate;
  private final RateLimitProperties properties;

  public RateLimitDecision checkAuthRequest(String clientKey) {
    return checkBucket(
        AUTH_KEY_PREFIX + clientKey,
        properties.authMaxRequests(),
        properties.authWindow(),
        "auth");
  }

  public RateLimitDecision checkCheckoutRequest(String clientKey) {
    return checkBucket(
        CHECKOUT_KEY_PREFIX + clientKey,
        properties.checkoutMaxRequests(),
        properties.checkoutWindow(),
        "checkout");
  }

  private RateLimitDecision checkBucket(
      String redisKey, int maxRequests, java.time.Duration window, String bucketName) {
    if (!properties.enabled()) {
      return new RateLimitDecision(true, maxRequests, 0);
    }

    long windowSeconds = Math.max(1L, window.toSeconds());
    try {
      String raw =
          redisTemplate.execute(
              FIXED_WINDOW_SCRIPT, List.of(redisKey), String.valueOf(windowSeconds));
      if (raw == null || !raw.contains(":")) {
        return new RateLimitDecision(true, maxRequests, 0);
      }

      String[] parts = raw.split(":", 2);
      long count = Long.parseLong(parts[0]);
      long retryAfter = Long.parseLong(parts[1]);
      long remaining = Math.max(0L, maxRequests - count);
      boolean allowed = count <= maxRequests;
      return new RateLimitDecision(allowed, remaining, allowed ? 0 : retryAfter);
    } catch (RuntimeException ex) {
      log.warn(
          "Redis {} rate-limiter unavailable for key '{}': {}",
          bucketName,
          redisKey,
          ex.getMessage());
      return new RateLimitDecision(true, maxRequests, 0);
    }
  }

  public record RateLimitDecision(boolean allowed, long remaining, long retryAfterSeconds) {}
}
