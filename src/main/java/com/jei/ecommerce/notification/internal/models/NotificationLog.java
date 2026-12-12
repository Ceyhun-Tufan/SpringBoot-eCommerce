package com.jei.ecommerce.notification.internal.models;

import com.jei.ecommerce.shared.utils.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "notification_logs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationLog {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @Column(name = "event_key", nullable = false, unique = true, length = 128, updatable = false)
  private String eventKey;

  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  @Column(name = "recipient_email", nullable = false, updatable = false, columnDefinition = "text")
  private String recipientEmail;

  @Enumerated(EnumType.STRING)
  @Column(name = "channel", nullable = false, length = 32, updatable = false)
  private NotificationChannel channel;

  @Column(name = "template", nullable = false, length = 64, updatable = false)
  private String template;

  @Column(name = "subject", nullable = false, updatable = false, columnDefinition = "text")
  private String subject;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "payload", nullable = false, updatable = false, columnDefinition = "jsonb")
  private Map<String, Object> payload = new LinkedHashMap<>();

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 32, updatable = false)
  private NotificationStatus status;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  private NotificationLog(
      UUID id,
      String eventKey,
      UUID userId,
      String recipientEmail,
      NotificationChannel channel,
      String template,
      String subject,
      Map<String, Object> payload,
      NotificationStatus status,
      Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.eventKey = Objects.requireNonNull(eventKey, "eventKey must not be null");
    this.userId = Objects.requireNonNull(userId, "userId must not be null");
    this.recipientEmail = Objects.requireNonNull(recipientEmail, "recipientEmail must not be null");
    this.channel = Objects.requireNonNull(channel, "channel must not be null");
    this.template = Objects.requireNonNull(template, "template must not be null");
    this.subject = Objects.requireNonNull(subject, "subject must not be null");
    this.payload = payload == null ? new LinkedHashMap<>() : new LinkedHashMap<>(payload);
    this.status = Objects.requireNonNull(status, "status must not be null");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
  }

  public static NotificationLog createEmail(
      String eventKey,
      UUID userId,
      String recipientEmail,
      String template,
      String subject,
      Map<String, Object> payload,
      NotificationStatus status,
      Instant createdAt) {
    return new NotificationLog(
        UuidV7Generator.next(),
        eventKey,
        userId,
        recipientEmail,
        NotificationChannel.EMAIL,
        template,
        subject,
        payload,
        status,
        createdAt);
  }

  public Map<String, Object> getPayload() {
    return Collections.unmodifiableMap(payload);
  }
}
