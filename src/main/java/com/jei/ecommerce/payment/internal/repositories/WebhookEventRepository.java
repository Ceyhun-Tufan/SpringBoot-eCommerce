package com.jei.ecommerce.payment.internal.repositories;

import java.sql.Timestamp;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Deduplicates incoming provider webhook event IDs atomically using PostgreSQL {@code ON CONFLICT
 * DO NOTHING} so replays never abort the active transaction.
 */
@Repository
@RequiredArgsConstructor
public class WebhookEventRepository {

  private final NamedParameterJdbcTemplate jdbcTemplate;

  public boolean recordIfNew(String eventId, String provider, String eventType, Instant receivedAt) {
    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("eventId", eventId)
            .addValue("provider", provider)
            .addValue("eventType", eventType)
            .addValue("receivedAt", Timestamp.from(receivedAt));

    int inserted =
        jdbcTemplate.update(
            """
            INSERT INTO webhook_events (event_id, provider, event_type, received_at)
            VALUES (:eventId, :provider, :eventType, :receivedAt)
            ON CONFLICT (event_id) DO NOTHING
            """,
            params);
    return inserted == 1;
  }
}
