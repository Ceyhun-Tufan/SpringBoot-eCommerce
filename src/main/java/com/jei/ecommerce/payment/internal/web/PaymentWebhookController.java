package com.jei.ecommerce.payment.internal.web;

import com.jei.ecommerce.payment.internal.services.PaymentWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webhooks/payments")
@RequiredArgsConstructor
@Tag(name = "Payment Webhooks", description = "HMAC-SHA256 signed provider webhook receiver")
public class PaymentWebhookController {

  public static final String TIMESTAMP_HEADER = "X-Webhook-Timestamp";
  public static final String SIGNATURE_HEADER = "X-Webhook-Signature";

  private final PaymentWebhookService webhookService;

  @PostMapping
  @Operation(
      summary = "Receive a signed payment provider webhook",
      description =
          "Verifies X-Webhook-Timestamp skew and HMAC-SHA256 X-Webhook-Signature over the raw body,"
              + " deduplicates by eventId, updates payment status, and publishes outbox events.")
  public WebhookAckResponse receiveWebhook(
      @Parameter(description = "Unix epoch seconds when the webhook was signed")
          @RequestHeader(name = TIMESTAMP_HEADER, required = false)
          String timestampHeader,
      @Parameter(description = "Lowercase hex HMAC-SHA256 of '<timestamp>.<rawBody>'")
          @RequestHeader(name = SIGNATURE_HEADER, required = false)
          String signatureHeader,
      @RequestBody String rawBody) {
    return webhookService.processSignedWebhook(timestampHeader, signatureHeader, rawBody);
  }
}
