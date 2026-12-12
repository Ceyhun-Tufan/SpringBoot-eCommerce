package com.jei.ecommerce.payment.internal.services;

import com.jei.ecommerce.order.api.OrderPort;
import com.jei.ecommerce.order.api.OrderSummary;
import com.jei.ecommerce.payment.api.PaymentQueryPort;
import com.jei.ecommerce.payment.api.PaymentSummary;
import com.jei.ecommerce.payment.internal.clients.PaymentGateway;
import com.jei.ecommerce.payment.internal.exceptions.InvalidPaymentStateException;
import com.jei.ecommerce.payment.internal.models.GatewayPaymentIntent;
import com.jei.ecommerce.payment.internal.models.Payment;
import com.jei.ecommerce.payment.internal.models.PaymentView;
import com.jei.ecommerce.payment.internal.repositories.PaymentRepository;
import com.jei.ecommerce.shared.exceptions.ConflictException;
import com.jei.ecommerce.shared.exceptions.ResourceNotFoundException;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import com.jei.ecommerce.shared.security.OwnershipGuard;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PaymentService implements PaymentQueryPort {

  private static final String ORDER_STATUS_PENDING_PAYMENT = "PENDING_PAYMENT";

  private final PaymentRepository paymentRepository;
  private final OrderPort orderPort;
  private final PaymentGateway paymentGateway;

  @Override
  @Transactional(readOnly = true)
  public Optional<PaymentSummary> findByOrderId(UUID orderId) {
    if (orderId == null) {
      return Optional.empty();
    }
    return paymentRepository.findByOrderId(orderId).map(PaymentService::toSummary);
  }

  @Transactional(readOnly = true)
  public PaymentView getPaymentForOrder(AuthPrincipal principal, UUID orderId) {
    Payment payment =
        paymentRepository
            .findByOrderId(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Payment for order", orderId));
    OwnershipGuard.requireOwnerOrAdmin(principal, payment.getUserId());
    return PaymentView.from(payment);
  }

  @Transactional
  public PaymentView createOrGetPaymentIntent(AuthPrincipal principal, UUID orderId) {
    Objects.requireNonNull(principal, "principal must not be null");
    Objects.requireNonNull(orderId, "orderId must not be null");

    OrderSummary order =
        orderPort
            .findOrderSummary(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    OwnershipGuard.requireOwnerOrAdmin(principal, order.userId());

    Optional<Payment> existing = paymentRepository.findByOrderId(orderId);
    if (existing.isPresent()) {
      return PaymentView.from(existing.get());
    }

    if (!ORDER_STATUS_PENDING_PAYMENT.equals(order.status())) {
      throw new InvalidPaymentStateException(
          "Cannot initiate payment for order %s in status %s".formatted(orderId, order.status()));
    }

    GatewayPaymentIntent intent =
        paymentGateway.createPaymentIntent(order.orderId(), order.totalMinor(), order.currency());

    Payment payment =
        Payment.initiate(
            order.orderId(),
            order.userId(),
            intent.provider(),
            intent.providerPaymentId(),
            intent.clientSecret(),
            order.totalMinor(),
            order.currency());

    try {
      Payment saved = paymentRepository.saveAndFlush(payment);
      return PaymentView.from(saved);
    } catch (DataIntegrityViolationException ex) {
      throw new ConflictException(
          "PAYMENT_ALREADY_EXISTS", "A payment intent already exists for order " + orderId);
    }
  }

  private static PaymentSummary toSummary(Payment payment) {
    return new PaymentSummary(
        payment.getId(),
        payment.getOrderId(),
        payment.getProvider(),
        payment.getProviderPaymentId(),
        payment.getAmountMinor(),
        payment.getCurrency(),
        payment.getStatus().name(),
        payment.getCreatedAt());
  }
}
