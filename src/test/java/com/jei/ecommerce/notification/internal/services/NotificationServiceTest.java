package com.jei.ecommerce.notification.internal.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jei.ecommerce.identity.api.IdentityQueryPort;
import com.jei.ecommerce.identity.api.UserSummary;
import com.jei.ecommerce.notification.internal.clients.NotificationSender;
import com.jei.ecommerce.notification.internal.models.NotificationLog;
import com.jei.ecommerce.notification.internal.models.NotificationStatus;
import com.jei.ecommerce.notification.internal.repositories.NotificationLogRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

  @Mock private NotificationLogRepository logRepository;
  @Mock private IdentityQueryPort identityQueryPort;
  @Mock private NotificationSender notificationSender;

  private NotificationService notificationService;

  @BeforeEach
  void setUp() {
    notificationService =
        new NotificationService(
            logRepository, identityQueryPort, notificationSender, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void skipsAlreadyProcessedEventKeyIdempotently() {
    when(logRepository.existsByEventKey("ORDER_PAID:123")).thenReturn(true);

    notificationService.sendOrderNotification(
        "ORDER_PAID:123", UUID.randomUUID(), "PAYMENT_RECEIPT", "Paid", Map.of());

    verify(identityQueryPort, never()).findById(any());
    verify(notificationSender, never()).sendEmail(any(), any(), any(), any());
    verify(logRepository, never()).saveAndFlush(any());
  }

  @Test
  void dispatchesEmailAndRecordsFailedStatusWhenSenderThrows() {
    UUID userId = UUID.randomUUID();
    when(logRepository.existsByEventKey("ORDER_PLACED:999")).thenReturn(false);
    when(identityQueryPort.findById(userId))
        .thenReturn(
            Optional.of(new UserSummary(userId, "buyer@example.com", "Buyer", "CUSTOMER", NOW)));
    doThrow(new RuntimeException("SMTP timeout"))
        .when(notificationSender)
        .sendEmail(any(), any(), any(), any());

    notificationService.sendOrderNotification(
        "ORDER_PLACED:999", userId, "ORDER_CONFIRMATION", "Confirmed", Map.of("orderId", "999"));

    ArgumentCaptor<NotificationLog> captor = ArgumentCaptor.forClass(NotificationLog.class);
    verify(logRepository).saveAndFlush(captor.capture());
    assertThat(captor.getValue().getStatus()).isEqualTo(NotificationStatus.FAILED);
    assertThat(captor.getValue().getRecipientEmail()).isEqualTo("buyer@example.com");
  }
}
