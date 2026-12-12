package com.jei.ecommerce.notification.api;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record NotificationRecord(
    UUID id,
    String eventKey,
    UUID userId,
    String recipientEmail,
    String channel,
    String template,
    String subject,
    Map<String, Object> payload,
    String status,
    Instant createdAt) {

  public NotificationRecord {
    payload = payload == null ? Map.of() : Map.copyOf(payload);
  }
}
