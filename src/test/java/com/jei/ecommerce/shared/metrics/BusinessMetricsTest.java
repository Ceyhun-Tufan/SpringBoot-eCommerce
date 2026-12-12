package com.jei.ecommerce.shared.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class BusinessMetricsTest {

  @Test
  void incrementsDomainCountersWithNormalizedTags() {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    BusinessMetrics metrics = new BusinessMetrics(registry);

    metrics.recordOrderPlaced("USD");
    metrics.recordOrderPlaced("usd");
    metrics.recordOrderCancelled("RESERVATION_EXPIRED");
    metrics.recordInventoryOversellPrevented();
    metrics.recordWebhookProcessed("PAYMENT_SUCCEEDED", "PROCESSED");
    metrics.recordWebhookRejected();

    assertThat(registry.get(BusinessMetrics.ORDERS_PLACED).tag("currency", "usd").counter().count())
        .isEqualTo(2.0);
    assertThat(
            registry
                .get(BusinessMetrics.ORDERS_CANCELLED)
                .tag("reason", "reservation_expired")
                .counter()
                .count())
        .isEqualTo(1.0);
    assertThat(registry.get(BusinessMetrics.INVENTORY_OVERSELL_PREVENTED).counter().count())
        .isEqualTo(1.0);
    assertThat(
            registry
                .get(BusinessMetrics.PAYMENT_WEBHOOKS_PROCESSED)
                .tag("event_type", "payment_succeeded")
                .tag("outcome", "processed")
                .counter()
                .count())
        .isEqualTo(1.0);
    assertThat(registry.get(BusinessMetrics.PAYMENT_WEBHOOKS_REJECTED).counter().count())
        .isEqualTo(1.0);
  }
}
