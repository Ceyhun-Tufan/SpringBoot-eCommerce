package com.jei.ecommerce.payment.internal.utils;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jei.ecommerce.payment.internal.exceptions.InvalidWebhookSignatureException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class WebhookSignatureVerifierTest {

  private static final String SECRET = "test-webhook-hmac-secret-at-least-32-characters";
  private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");
  private static final Duration TOLERANCE = Duration.ofMinutes(5);

  @Test
  void acceptsValidSignatureWithinToleranceWindow() {
    String payload = """
        {"eventId":"evt_1","providerPaymentId":"pi_mock_1","eventType":"PAYMENT_SUCCEEDED"}
        """;
    long ts = NOW.minusSeconds(30).getEpochSecond();
    String signature = WebhookSignatureVerifier.sign(SECRET, ts, payload);

    assertThatCode(
            () ->
                WebhookSignatureVerifier.verify(
                    SECRET, String.valueOf(ts), signature, payload, NOW, TOLERANCE))
        .doesNotThrowAnyException();
  }

  @Test
  void rejectsTamperedPayloadOrWrongSecret() {
    String original = """
        {"eventId":"evt_1","providerPaymentId":"pi_mock_1","eventType":"PAYMENT_SUCCEEDED"}
        """;
    String tampered = """
        {"eventId":"evt_1","providerPaymentId":"pi_mock_2","eventType":"PAYMENT_SUCCEEDED"}
        """;
    long ts = NOW.getEpochSecond();
    String signature = WebhookSignatureVerifier.sign(SECRET, ts, original);

    assertThatThrownBy(
            () ->
                WebhookSignatureVerifier.verify(
                    SECRET, String.valueOf(ts), signature, tampered, NOW, TOLERANCE))
        .isInstanceOf(InvalidWebhookSignatureException.class);

    assertThatThrownBy(
            () ->
                WebhookSignatureVerifier.verify(
                    "another-different-secret-at-least-32-characters",
                    String.valueOf(ts),
                    signature,
                    original,
                    NOW,
                    TOLERANCE))
        .isInstanceOf(InvalidWebhookSignatureException.class);
  }

  @Test
  void rejectsStaleOrMissingTimestamp() {
    String payload = "{}";
    long staleTs = NOW.minusSeconds(301).getEpochSecond();
    String signature = WebhookSignatureVerifier.sign(SECRET, staleTs, payload);

    assertThatThrownBy(
            () ->
                WebhookSignatureVerifier.verify(
                    SECRET, String.valueOf(staleTs), signature, payload, NOW, TOLERANCE))
        .isInstanceOf(InvalidWebhookSignatureException.class);

    assertThatThrownBy(
            () -> WebhookSignatureVerifier.verify(SECRET, null, signature, payload, NOW, TOLERANCE))
        .isInstanceOf(InvalidWebhookSignatureException.class);
  }
}
