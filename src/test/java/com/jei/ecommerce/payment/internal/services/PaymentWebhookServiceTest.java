package com.jei.ecommerce.payment.internal.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jei.ecommerce.payment.api.PaymentFailedEvent;
import com.jei.ecommerce.payment.api.PaymentSucceededEvent;
import com.jei.ecommerce.payment.internal.config.PaymentProperties;
import com.jei.ecommerce.payment.internal.models.Payment;
import com.jei.ecommerce.payment.internal.models.PaymentStatus;
import com.jei.ecommerce.payment.internal.repositories.PaymentRepository;
import com.jei.ecommerce.payment.internal.repositories.WebhookEventRepository;
import com.jei.ecommerce.payment.internal.utils.WebhookSignatureVerifier;
import com.jei.ecommerce.payment.internal.web.WebhookAckResponse;
import com.jei.ecommerce.shared.metrics.BusinessMetrics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class PaymentWebhookServiceTest {

  private static final String SECRET = "unit-test-webhook-secret-must-be-32-chars-minimum";
  private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

  @Mock private WebhookEventRepository webhookEventRepository;
  @Mock private PaymentRepository paymentRepository;
  @Mock private ApplicationEventPublisher eventPublisher;

  private PaymentWebhookService service;

  @BeforeEach
  void setUp() {
    PaymentProperties properties = new PaymentProperties("mock", SECRET, Duration.ofMinutes(5));
    service =
        new PaymentWebhookService(
            properties,
            webhookEventRepository,
            paymentRepository,
            eventPublisher,
            BusinessMetrics.noop(),
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void processesPaymentSucceededWebhookAndPublishesEvent() {
    UUID orderId = UUID.randomUUID();
    Payment payment =
        Payment.initiate(
            orderId, UUID.randomUUID(), "mock", "pi_mock_abc", "pi_mock_abc_sec", 19900L, "USD");
    String rawBody =
        """
        {"eventId":"evt_ok_1","providerPaymentId":"pi_mock_abc","eventType":"PAYMENT_SUCCEEDED"}
        """;
    long ts = NOW.getEpochSecond();
    String sig = WebhookSignatureVerifier.sign(SECRET, ts, rawBody);

    when(webhookEventRepository.recordIfNew("evt_ok_1", "mock", "PAYMENT_SUCCEEDED", NOW))
        .thenReturn(true);
    when(paymentRepository.findByProviderPaymentId("pi_mock_abc")).thenReturn(Optional.of(payment));
    when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

    WebhookAckResponse ack = service.processSignedWebhook(String.valueOf(ts), sig, rawBody);

    assertThat(ack.outcome()).isEqualTo("PROCESSED");
    assertThat(ack.paymentStatus()).isEqualTo("SUCCEEDED");
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);

    ArgumentCaptor<PaymentSucceededEvent> captor =
        ArgumentCaptor.forClass(PaymentSucceededEvent.class);
    verify(eventPublisher).publishEvent(captor.capture());
    assertThat(captor.getValue().orderId()).isEqualTo(orderId);
  }

  @Test
  void processesPaymentFailedWebhookAndPublishesEvent() {
    UUID orderId = UUID.randomUUID();
    Payment payment =
        Payment.initiate(
            orderId, UUID.randomUUID(), "mock", "pi_mock_fail", "pi_mock_fail_sec", 5000L, "USD");
    String rawBody =
        """
        {"eventId":"evt_fail_1","providerPaymentId":"pi_mock_fail","eventType":"PAYMENT_FAILED","failureReason":"CARD_DECLINED"}
        """;
    long ts = NOW.getEpochSecond();
    String sig = WebhookSignatureVerifier.sign(SECRET, ts, rawBody);

    when(webhookEventRepository.recordIfNew("evt_fail_1", "mock", "PAYMENT_FAILED", NOW))
        .thenReturn(true);
    when(paymentRepository.findByProviderPaymentId("pi_mock_fail"))
        .thenReturn(Optional.of(payment));
    when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

    WebhookAckResponse ack = service.processSignedWebhook(String.valueOf(ts), sig, rawBody);

    assertThat(ack.outcome()).isEqualTo("PROCESSED");
    assertThat(ack.paymentStatus()).isEqualTo("FAILED");
    assertThat(payment.getFailureReason()).isEqualTo("CARD_DECLINED");

    ArgumentCaptor<PaymentFailedEvent> captor = ArgumentCaptor.forClass(PaymentFailedEvent.class);
    verify(eventPublisher).publishEvent(captor.capture());
    assertThat(captor.getValue().orderId()).isEqualTo(orderId);
    assertThat(captor.getValue().failureReason()).isEqualTo("CARD_DECLINED");
  }

  @Test
  void ignoresDuplicateWebhookEventIdIdempotently() {
    String rawBody =
        """
        {"eventId":"evt_dup_1","providerPaymentId":"pi_mock_abc","eventType":"PAYMENT_SUCCEEDED"}
        """;
    long ts = NOW.getEpochSecond();
    String sig = WebhookSignatureVerifier.sign(SECRET, ts, rawBody);

    when(webhookEventRepository.recordIfNew("evt_dup_1", "mock", "PAYMENT_SUCCEEDED", NOW))
        .thenReturn(false);

    WebhookAckResponse ack = service.processSignedWebhook(String.valueOf(ts), sig, rawBody);

    assertThat(ack.outcome()).isEqualTo("DUPLICATE_IGNORED");
    verify(paymentRepository, never()).findByProviderPaymentId(any());
    verify(eventPublisher, never()).publishEvent(any());
  }

  @Test
  void ignoresSecondDistinctEventOncePaymentIsTerminal() {
    Payment payment =
        Payment.initiate(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "mock",
            "pi_mock_done",
            "pi_mock_done_sec",
            1000L,
            "USD");
    payment.markSucceeded();
    String rawBody =
        """
        {"eventId":"evt_late_2","providerPaymentId":"pi_mock_done","eventType":"PAYMENT_FAILED"}
        """;
    long ts = NOW.getEpochSecond();
    String sig = WebhookSignatureVerifier.sign(SECRET, ts, rawBody);

    when(webhookEventRepository.recordIfNew("evt_late_2", "mock", "PAYMENT_FAILED", NOW))
        .thenReturn(true);
    when(paymentRepository.findByProviderPaymentId(eq("pi_mock_done")))
        .thenReturn(Optional.of(payment));

    WebhookAckResponse ack = service.processSignedWebhook(String.valueOf(ts), sig, rawBody);

    assertThat(ack.outcome()).isEqualTo("TERMINAL_STATE_IGNORED");
    verify(eventPublisher, never()).publishEvent(any());
  }
}
