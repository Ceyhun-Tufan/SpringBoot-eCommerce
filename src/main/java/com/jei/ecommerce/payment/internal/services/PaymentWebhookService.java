package com.jei.ecommerce.payment.internal.services;

import com.jei.ecommerce.payment.api.PaymentFailedEvent;
import com.jei.ecommerce.payment.api.PaymentSucceededEvent;
import com.jei.ecommerce.payment.internal.config.PaymentProperties;
import com.jei.ecommerce.payment.internal.exceptions.InvalidWebhookSignatureException;
import com.jei.ecommerce.payment.internal.models.Payment;
import com.jei.ecommerce.payment.internal.models.PaymentStatus;
import com.jei.ecommerce.payment.internal.repositories.PaymentRepository;
import com.jei.ecommerce.payment.internal.repositories.WebhookEventRepository;
import com.jei.ecommerce.payment.internal.utils.WebhookSignatureVerifier;
import com.jei.ecommerce.payment.internal.web.PaymentWebhookPayload;
import com.jei.ecommerce.payment.internal.web.WebhookAckResponse;
import com.jei.ecommerce.shared.exceptions.ResourceNotFoundException;
import com.jei.ecommerce.shared.metrics.BusinessMetrics;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentWebhookService {

  public static final String EVENT_PAYMENT_SUCCEEDED = "PAYMENT_SUCCEEDED";
  public static final String EVENT_PAYMENT_FAILED = "PAYMENT_FAILED";

  private final PaymentProperties paymentProperties;
  private final WebhookEventRepository webhookEventRepository;
  private final PaymentRepository paymentRepository;
  private final ApplicationEventPublisher eventPublisher;
  private final BusinessMetrics businessMetrics;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  @Transactional
  public WebhookAckResponse processSignedWebhook(
      String timestampHeader, String signatureHeader, String rawPayload) {
    Instant now = Instant.now(clock);
    try {
      WebhookSignatureVerifier.verify(
          paymentProperties.webhookSecret(),
          timestampHeader,
          signatureHeader,
          rawPayload == null ? "" : rawPayload,
          now,
          paymentProperties.webhookTolerance());
    } catch (InvalidWebhookSignatureException ex) {
      businessMetrics.recordWebhookRejected();
      throw ex;
    }

    PaymentWebhookPayload payload = parsePayload(rawPayload);
    validatePayload(payload);

    String normalizedEventType = payload.eventType().trim().toUpperCase(Locale.ROOT);
    boolean isNew = webhookEventRepository.recordIfNew(
        payload.eventId().trim(), paymentProperties.provider(), normalizedEventType, now);
    if (!isNew) {
      log.info("Ignoring duplicate payment webhook event {}", payload.eventId());
      businessMetrics.recordWebhookProcessed(normalizedEventType, "duplicate");
      return WebhookAckResponse.duplicate(payload.eventId().trim());
    }

    Payment payment = paymentRepository
        .findByProviderPaymentId(payload.providerPaymentId().trim())
        .orElseThrow(
            () -> new ResourceNotFoundException("Payment", payload.providerPaymentId().trim()));

    if (payment.getStatus() != PaymentStatus.INITIATED) {
      log.warn(
          "Payment {} already in terminal status {} when receiving webhook {}",
          payment.getId(),
          payment.getStatus(),
          payload.eventId());
      businessMetrics.recordWebhookProcessed(normalizedEventType, "terminal_ignored");
      return WebhookAckResponse.ignored(payload.eventId().trim(), payment.getStatus().name());
    }

    switch (normalizedEventType) {
      case EVENT_PAYMENT_SUCCEEDED -> {
        payment.markSucceeded();
        paymentRepository.saveAndFlush(payment);
        eventPublisher.publishEvent(
            new PaymentSucceededEvent(
                payment.getId(),
                payment.getOrderId(),
                payment.getProviderPaymentId(),
                payment.getAmountMinor(),
                payment.getCurrency(),
                now));
      }
      case EVENT_PAYMENT_FAILED -> {
        payment.markFailed(payload.failureReason());
        paymentRepository.saveAndFlush(payment);
        eventPublisher.publishEvent(
            new PaymentFailedEvent(
                payment.getId(),
                payment.getOrderId(),
                payment.getProviderPaymentId(),
                payment.getFailureReason(),
                now));
      }
      default ->
        throw new IllegalArgumentException(
            "Unsupported payment webhook eventType: " + normalizedEventType);
    }

    businessMetrics.recordWebhookProcessed(normalizedEventType, "processed");
    return WebhookAckResponse.processed(payload.eventId().trim(), payment.getStatus().name());
  }

  private PaymentWebhookPayload parsePayload(String rawPayload) {
    if (rawPayload == null || rawPayload.isBlank()) {
      throw new IllegalArgumentException("Webhook payload must not be empty");
    }
    try {
      return objectMapper.readValue(rawPayload, PaymentWebhookPayload.class);
    } catch (JacksonException ex) {
      throw new IllegalArgumentException("Malformed webhook JSON payload", ex);
    }
  }

  private static void validatePayload(PaymentWebhookPayload payload) {
    if (payload == null) {
      throw new IllegalArgumentException("Webhook payload must not be null");
    }
    if (payload.eventId() == null || payload.eventId().isBlank()) {
      throw new IllegalArgumentException("eventId is required");
    }
    if (payload.providerPaymentId() == null || payload.providerPaymentId().isBlank()) {
      throw new IllegalArgumentException("providerPaymentId is required");
    }
    if (payload.eventType() == null || payload.eventType().isBlank()) {
      throw new IllegalArgumentException("eventType is required");
    }
  }
}
