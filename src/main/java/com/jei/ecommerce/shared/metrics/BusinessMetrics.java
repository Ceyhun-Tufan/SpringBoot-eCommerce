package com.jei.ecommerce.shared.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Domain-level Micrometer business metrics exposed to Prometheus at
 * {@code /actuator/prometheus}.
 */
@Component
@RequiredArgsConstructor
public class BusinessMetrics {

  public static final String ORDERS_PLACED = "ecommerce.orders.placed";
  public static final String ORDERS_CANCELLED = "ecommerce.orders.cancelled";
  public static final String INVENTORY_OVERSELL_PREVENTED = "ecommerce.inventory.oversell.prevented";
  public static final String PAYMENT_WEBHOOKS_PROCESSED = "ecommerce.payment.webhooks.processed";
  public static final String PAYMENT_WEBHOOKS_REJECTED = "ecommerce.payment.webhooks.rejected";

  private final MeterRegistry meterRegistry;

  public static BusinessMetrics noop() {
    return new BusinessMetrics(new SimpleMeterRegistry());
  }

  public void recordOrderPlaced(String currency) {
    Counter.builder(ORDERS_PLACED)
        .description("Total number of orders placed successfully")
        .tag("currency", normalizeTag(currency))
        .register(meterRegistry)
        .increment();
  }

  public void recordOrderCancelled(String reasonCategory) {
    Counter.builder(ORDERS_CANCELLED)
        .description("Total number of orders cancelled")
        .tag("reason", normalizeTag(reasonCategory))
        .register(meterRegistry)
        .increment();
  }

  public void recordInventoryOversellPrevented() {
    Counter.builder(INVENTORY_OVERSELL_PREVENTED)
        .description("Atomic stock reservation rejections preventing inventory oversell")
        .register(meterRegistry)
        .increment();
  }

  public void recordWebhookProcessed(String eventType, String outcome) {
    Counter.builder(PAYMENT_WEBHOOKS_PROCESSED)
        .description("Payment provider webhooks accepted after signature verification")
        .tag("event_type", normalizeTag(eventType))
        .tag("outcome", normalizeTag(outcome))
        .register(meterRegistry)
        .increment();
  }

  public void recordWebhookRejected() {
    Counter.builder(PAYMENT_WEBHOOKS_REJECTED)
        .description("Payment webhooks rejected due to invalid HMAC signature or stale timestamp")
        .register(meterRegistry)
        .increment();
  }

  private static String normalizeTag(String raw) {
    if (raw == null || raw.isBlank()) {
      return "unknown";
    }
    String cleaned = raw.trim().toLowerCase(Locale.ROOT);
    return cleaned.length() > 32 ? cleaned.substring(0, 32) : cleaned;
  }
}
