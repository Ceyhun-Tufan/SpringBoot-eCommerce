package com.jei.ecommerce.payment.internal.models;

import com.jei.ecommerce.payment.internal.exceptions.InvalidPaymentStateException;
import com.jei.ecommerce.shared.models.AuditableEntity;
import com.jei.ecommerce.shared.utils.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.Currency;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "payments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment extends AuditableEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @Column(name = "order_id", nullable = false, unique = true, updatable = false)
  private UUID orderId;

  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  @Column(name = "provider", nullable = false, length = 32, updatable = false)
  private String provider;

  @Column(name = "provider_payment_id", nullable = false, unique = true, length = 128)
  private String providerPaymentId;

  @Column(name = "client_secret", nullable = false, length = 128)
  private String clientSecret;

  @Column(name = "amount_minor", nullable = false, updatable = false)
  private long amountMinor;

  @Column(name = "currency", nullable = false, length = 3, updatable = false)
  private String currency;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 32)
  private PaymentStatus status;

  @Column(name = "failure_reason", columnDefinition = "text")
  private String failureReason;

  @Version
  @Column(name = "version", nullable = false)
  private Long version;

  private Payment(
      UUID id,
      UUID orderId,
      UUID userId,
      String provider,
      String providerPaymentId,
      String clientSecret,
      long amountMinor,
      String currency) {
    if (amountMinor < 0) {
      throw new IllegalArgumentException("amountMinor must not be negative");
    }
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.orderId = Objects.requireNonNull(orderId, "orderId must not be null");
    this.userId = Objects.requireNonNull(userId, "userId must not be null");
    this.provider = Objects.requireNonNull(provider, "provider must not be null").trim();
    this.providerPaymentId =
        Objects.requireNonNull(providerPaymentId, "providerPaymentId must not be null").trim();
    this.clientSecret =
        Objects.requireNonNull(clientSecret, "clientSecret must not be null").trim();
    this.amountMinor = amountMinor;
    this.currency = normalizeCurrency(currency);
    this.status = PaymentStatus.INITIATED;
  }

  public static Payment initiate(
      UUID orderId,
      UUID userId,
      String provider,
      String providerPaymentId,
      String clientSecret,
      long amountMinor,
      String currency) {
    return new Payment(
        UuidV7Generator.next(),
        orderId,
        userId,
        provider,
        providerPaymentId,
        clientSecret,
        amountMinor,
        currency);
  }

  public void markSucceeded() {
    transitionTo(PaymentStatus.SUCCEEDED);
    this.failureReason = null;
  }

  public void markFailed(String reason) {
    transitionTo(PaymentStatus.FAILED);
    this.failureReason = (reason == null || reason.isBlank()) ? "PAYMENT_DECLINED" : reason.trim();
  }

  public void markRefunded() {
    transitionTo(PaymentStatus.REFUNDED);
  }

  private void transitionTo(PaymentStatus target) {
    if (!this.status.canTransitionTo(target)) {
      throw new InvalidPaymentStateException(
          "Cannot transition payment %s from %s to %s".formatted(id, status, target));
    }
    this.status = target;
  }

  private static String normalizeCurrency(String rawCurrency) {
    Objects.requireNonNull(rawCurrency, "currency must not be null");
    String normalized = rawCurrency.trim().toUpperCase(Locale.ROOT);
    Currency.getInstance(normalized);
    return normalized;
  }
}
