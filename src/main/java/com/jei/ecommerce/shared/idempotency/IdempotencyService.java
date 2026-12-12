package com.jei.ecommerce.shared.idempotency;

import com.jei.ecommerce.shared.exceptions.IdempotencyMismatchException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Transactional idempotency gate backed by PostgreSQL {@code idempotency_keys} and transaction-
 * scoped advisory locks ({@code pg_advisory_xact_lock}).
 *
 * <p>Serializes concurrent retries on the same scoped key so double-clicks never execute side
 * effects twice, replays cached responses on identical payload retries, and rejects reused keys
 * with differing payloads with {@link IdempotencyMismatchException} (HTTP 422).
 */
@Service
@RequiredArgsConstructor
public class IdempotencyService {

  public static final int MAX_KEY_LENGTH = 128;

  private final NamedParameterJdbcTemplate jdbcTemplate;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  @Transactional(propagation = Propagation.MANDATORY)
  public <T> IdempotencyResult<T> executeInTransaction(
      String scope,
      UUID userId,
      String rawKey,
      Object requestPayload,
      int successStatus,
      Duration ttl,
      Class<T> responseType,
      Supplier<T> action) {
    Objects.requireNonNull(scope, "scope must not be null");
    Objects.requireNonNull(userId, "userId must not be null");
    Objects.requireNonNull(ttl, "ttl must not be null");
    Objects.requireNonNull(responseType, "responseType must not be null");
    Objects.requireNonNull(action, "action must not be null");

    String validatedKey = validateRawKey(rawKey);
    String scopedKey = computeScopedKey(scope, userId, validatedKey);
    String requestHash = hashPayload(requestPayload);
    Instant now = Instant.now(clock);

    // Transaction-scoped advisory lock serializes concurrent retries for the same (scope, user, key).
    jdbcTemplate.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended(:scopedKey, 0))",
        Map.of("scopedKey", scopedKey),
        Object.class);

    StoredRecord existing = findExisting(scopedKey);
    if (existing != null) {
      if (existing.expiresAt().isAfter(now)) {
        if (!existing.requestHash().equals(requestHash)) {
          throw new IdempotencyMismatchException(
              "Idempotency-Key was already used with a different request payload");
        }
        T cachedBody = objectMapper.readValue(existing.responseBodyJson(), responseType);
        return new IdempotencyResult<>(existing.responseStatus(), cachedBody, true);
      }
      // Expired key: clear and execute freshly.
      jdbcTemplate.update(
          "DELETE FROM idempotency_keys WHERE key = :key", Map.of("key", scopedKey));
    }

    T result = action.get();
    String serializedResponse = objectMapper.writeValueAsString(result);
    Instant expiresAt = now.plus(ttl);

    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("key", scopedKey)
            .addValue("userId", userId)
            .addValue("requestHash", requestHash)
            .addValue("responseStatus", successStatus)
            .addValue("responseBody", serializedResponse)
            .addValue("createdAt", Timestamp.from(now))
            .addValue("expiresAt", Timestamp.from(expiresAt));

    jdbcTemplate.update(
        """
        INSERT INTO idempotency_keys (key, user_id, request_hash, response_status, response_body, created_at, expires_at)
        VALUES (:key, :userId, :requestHash, :responseStatus, CAST(:responseBody AS jsonb), :createdAt, :expiresAt)
        """,
        params);

    return new IdempotencyResult<>(successStatus, result, false);
  }

  @Transactional
  public int deleteExpiredBatch(int batchSize) {
    int safeBatch = Math.max(1, batchSize);
    return jdbcTemplate.update(
        """
        DELETE FROM idempotency_keys
        WHERE key IN (
            SELECT key FROM idempotency_keys WHERE expires_at <= :now LIMIT :batchSize
        )
        """,
        Map.of("now", Timestamp.from(Instant.now(clock)), "batchSize", safeBatch));
  }

  public String hashPayload(Object payload) {
    String json = payload == null ? "null" : objectMapper.writeValueAsString(payload);
    return sha256Hex(json);
  }

  public static String computeScopedKey(String scope, UUID userId, String rawKey) {
    return sha256Hex(scope + ":" + userId + ":" + rawKey);
  }

  private static String validateRawKey(String rawKey) {
    if (rawKey == null || rawKey.isBlank()) {
      throw new IllegalArgumentException("Idempotency-Key header is required");
    }
    String trimmed = rawKey.trim();
    if (trimmed.length() > MAX_KEY_LENGTH) {
      throw new IllegalArgumentException(
          "Idempotency-Key header must not exceed %d characters".formatted(MAX_KEY_LENGTH));
    }
    return trimmed;
  }

  private StoredRecord findExisting(String scopedKey) {
    List<StoredRecord> rows =
        jdbcTemplate.query(
            """
            SELECT request_hash, response_status, response_body::text AS response_body_text, expires_at
            FROM idempotency_keys
            WHERE key = :key
            """,
            Map.of("key", scopedKey),
            (rs, rowNum) ->
                new StoredRecord(
                    rs.getString("request_hash"),
                    rs.getInt("response_status"),
                    rs.getString("response_body_text"),
                    rs.getTimestamp("expires_at").toInstant()));
    return rows.isEmpty() ? null : rows.getFirst();
  }

  private static String sha256Hex(String input) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
    }
  }

  private record StoredRecord(
      String requestHash, int responseStatus, String responseBodyJson, Instant expiresAt) {}
}
