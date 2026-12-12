package com.jei.ecommerce.payment.internal.services;

import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.order.api.OrderPort;
import com.jei.ecommerce.payment.api.PaymentFailedEvent;
import com.jei.ecommerce.payment.api.PaymentSucceededEvent;
import com.jei.ecommerce.shared.exceptions.ConflictException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Completes or compensates the checkout saga asynchronously from Spring Modulith's transactional
 * outbox when payment outcomes arrive.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentSagaListener {

  private final OrderPort orderPort;
  private final InventoryPort inventoryPort;

  @ApplicationModuleListener
  public void onPaymentSucceeded(PaymentSucceededEvent event) {
    log.info(
        "Completing order {} and committing reserved inventory after payment {}",
        event.orderId(),
        event.paymentId());
    try {
      orderPort.markOrderPaid(event.orderId());
      inventoryPort.commitReservation(event.orderId());
    } catch (ConflictException ex) {
      log.error(
          "Order {} could not transition to PAID for succeeded payment {} (requires manual refund"
              + " reconciliation): {}",
          event.orderId(),
          event.paymentId(),
          ex.getMessage());
    }
  }

  @ApplicationModuleListener
  public void onPaymentFailed(PaymentFailedEvent event) {
    log.info(
        "Cancelling order {} and releasing reserved inventory after failed payment {}",
        event.orderId(),
        event.paymentId());
    String reason =
        event.failureReason() == null || event.failureReason().isBlank()
            ? "PAYMENT_FAILED"
            : "PAYMENT_FAILED: " + event.failureReason();
    try {
      orderPort.markOrderCancelled(event.orderId(), reason);
    } catch (ConflictException ex) {
      log.warn(
          "Order {} was not cancellable after failed payment {}: {}",
          event.orderId(),
          event.paymentId(),
          ex.getMessage());
    }
  }
}
