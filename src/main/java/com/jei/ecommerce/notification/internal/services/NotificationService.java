package com.jei.ecommerce.notification.internal.services;

import com.jei.ecommerce.identity.api.IdentityQueryPort;
import com.jei.ecommerce.identity.api.UserSummary;
import com.jei.ecommerce.notification.api.NotificationQueryPort;
import com.jei.ecommerce.notification.api.NotificationRecord;
import com.jei.ecommerce.notification.internal.clients.NotificationSender;
import com.jei.ecommerce.notification.internal.models.NotificationLog;
import com.jei.ecommerce.notification.internal.models.NotificationStatus;
import com.jei.ecommerce.notification.internal.repositories.NotificationLogRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService implements NotificationQueryPort {

  private final NotificationLogRepository logRepository;
  private final IdentityQueryPort identityQueryPort;
  private final NotificationSender notificationSender;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true)
  public List<NotificationRecord> findByUserId(UUID userId) {
    if (userId == null) {
      return List.of();
    }
    return logRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
        .map(NotificationService::toRecord)
        .toList();
  }

  @Transactional
  public void sendOrderNotification(
      String eventKey, UUID userId, String template, String subject, Map<String, Object> payload) {
    if (logRepository.existsByEventKey(eventKey)) {
      log.debug("Notification already recorded for eventKey={}; skipping duplicate", eventKey);
      return;
    }

    Optional<UserSummary> user = identityQueryPort.findById(userId);
    if (user.isEmpty()) {
      log.warn("Skipping notification {} because user {} was not found", eventKey, userId);
      return;
    }

    String email = user.get().email();
    NotificationStatus status = NotificationStatus.SENT;
    try {
      notificationSender.sendEmail(email, template, subject, payload);
    } catch (RuntimeException ex) {
      log.error("Failed to dispatch notification {} to {}", eventKey, email, ex);
      status = NotificationStatus.FAILED;
    }

    NotificationLog entry =
        NotificationLog.createEmail(
            eventKey, userId, email, template, subject, payload, status, Instant.now(clock));
    logRepository.saveAndFlush(entry);
  }

  private static NotificationRecord toRecord(NotificationLog entry) {
    return new NotificationRecord(
        entry.getId(),
        entry.getEventKey(),
        entry.getUserId(),
        entry.getRecipientEmail(),
        entry.getChannel().name(),
        entry.getTemplate(),
        entry.getSubject(),
        entry.getPayload(),
        entry.getStatus().name(),
        entry.getCreatedAt());
  }
}
