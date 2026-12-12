package com.jei.ecommerce.payment.internal.web;

public record WebhookAckResponse(String eventId, String outcome, String paymentStatus) {

  public static WebhookAckResponse processed(String eventId, String paymentStatus) {
    return new WebhookAckResponse(eventId, "PROCESSED", paymentStatus);
  }

  public static WebhookAckResponse duplicate(String eventId) {
    return new WebhookAckResponse(eventId, "DUPLICATE_IGNORED", null);
  }

  public static WebhookAckResponse ignored(String eventId, String paymentStatus) {
    return new WebhookAckResponse(eventId, "TERMINAL_STATE_IGNORED", paymentStatus);
  }
}
