package com.jei.ecommerce.payment.internal.utils;

import com.jei.ecommerce.payment.internal.exceptions.InvalidWebhookSignatureException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Pure HMAC-SHA256 webhook signer and constant-time verifier with timestamp replay-window
 * enforcement.
 */
public final class WebhookSignatureVerifier {

  private static final String HMAC_SHA256 = "HmacSHA256";

  private WebhookSignatureVerifier() {}

  public static String sign(String secret, long epochSeconds, String rawPayload) {
    Objects.requireNonNull(secret, "secret must not be null");
    Objects.requireNonNull(rawPayload, "rawPayload must not be null");
    String signingInput = epochSeconds + "." + rawPayload;
    try {
      Mac mac = Mac.getInstance(HMAC_SHA256);
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
      byte[] digest = mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (GeneralSecurityException ex) {
      throw new IllegalStateException("Unable to compute HMAC-SHA256 signature", ex);
    }
  }

  public static void verify(
      String secret,
      String rawTimestampHeader,
      String providedSignatureHeader,
      String rawPayload,
      Instant now,
      Duration maxTolerance) {
    if (rawTimestampHeader == null || rawTimestampHeader.isBlank()) {
      throw new InvalidWebhookSignatureException("Missing X-Webhook-Timestamp header");
    }
    if (providedSignatureHeader == null || providedSignatureHeader.isBlank()) {
      throw new InvalidWebhookSignatureException("Missing X-Webhook-Signature header");
    }

    long epochSeconds;
    try {
      epochSeconds = Long.parseLong(rawTimestampHeader.trim());
    } catch (NumberFormatException ex) {
      throw new InvalidWebhookSignatureException("Malformed X-Webhook-Timestamp header");
    }

    Instant webhookInstant = Instant.ofEpochSecond(epochSeconds);
    Duration skew = Duration.between(webhookInstant, now).abs();
    if (skew.compareTo(maxTolerance) > 0) {
      throw new InvalidWebhookSignatureException(
          "Webhook timestamp outside allowed tolerance window");
    }

    String normalizedProvided = providedSignatureHeader.trim().toLowerCase(Locale.ROOT);
    String expectedHex = sign(secret, epochSeconds, rawPayload);

    boolean valid =
        MessageDigest.isEqual(
            expectedHex.getBytes(StandardCharsets.UTF_8),
            normalizedProvided.getBytes(StandardCharsets.UTF_8));
    if (!valid) {
      throw new InvalidWebhookSignatureException("Invalid webhook HMAC signature");
    }
  }
}
