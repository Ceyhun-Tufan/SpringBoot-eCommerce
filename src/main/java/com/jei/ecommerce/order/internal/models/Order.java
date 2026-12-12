package com.jei.ecommerce.order.internal.models;

import com.jei.ecommerce.order.internal.exceptions.InvalidOrderStateException;
import com.jei.ecommerce.shared.models.AuditableEntity;
import com.jei.ecommerce.shared.utils.UuidV7Generator;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "orders")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order extends AuditableEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 32)
  private OrderStatus status;

  @Column(name = "subtotal_minor", nullable = false)
  private long subtotalMinor;

  @Column(name = "total_minor", nullable = false)
  private long totalMinor;

  @Column(name = "currency", nullable = false, length = 3)
  private String currency;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "shipping_address", nullable = false, columnDefinition = "jsonb")
  private ShippingAddress shippingAddress;

  @Column(name = "cancellation_reason", columnDefinition = "text")
  private String cancellationReason;

  @Version
  @Column(name = "version", nullable = false)
  private Long version;

  @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("id ASC")
  private List<OrderItem> items = new ArrayList<>();

  private Order(UUID id, UUID userId, String currency, ShippingAddress shippingAddress) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.userId = Objects.requireNonNull(userId, "userId must not be null");
    this.currency = normalizeCurrency(currency);
    this.shippingAddress = Objects.requireNonNull(shippingAddress, "shippingAddress must not be null");
    this.status = OrderStatus.PENDING_PAYMENT;
    this.subtotalMinor = 0L;
    this.totalMinor = 0L;
  }

  public static Order createPending(
      UUID userId, String currency, ShippingAddress shippingAddress) {
    return new Order(UuidV7Generator.next(), userId, currency, shippingAddress);
  }

  public OrderItem addItem(
      UUID skuId,
      UUID productId,
      String productNameSnapshot,
      String skuCodeSnapshot,
      long unitPriceMinor,
      int quantity) {
    if (this.status != OrderStatus.PENDING_PAYMENT) {
      throw new InvalidOrderStateException("Items can only be added while order is PENDING_PAYMENT");
    }
    OrderItem item =
        OrderItem.create(
            this, skuId, productId, productNameSnapshot, skuCodeSnapshot, unitPriceMinor, quantity);
    this.items.add(item);
    this.subtotalMinor = Math.addExact(this.subtotalMinor, item.getLineTotalMinor());
    this.totalMinor = this.subtotalMinor;
    return item;
  }

  public List<OrderItem> getItems() {
    return Collections.unmodifiableList(items);
  }

  public void markPaid() {
    transitionTo(OrderStatus.PAID);
  }

  public void markFulfilled() {
    transitionTo(OrderStatus.FULFILLED);
  }

  public void cancel(String reason) {
    transitionTo(OrderStatus.CANCELLED);
    this.cancellationReason =
        (reason == null || reason.isBlank()) ? "CUSTOMER_REQUESTED" : reason.trim();
  }

  public void markRefunded() {
    transitionTo(OrderStatus.REFUNDED);
  }

  private void transitionTo(OrderStatus target) {
    if (!this.status.canTransitionTo(target)) {
      throw new InvalidOrderStateException(
          "Cannot transition order %s from %s to %s".formatted(id, status, target));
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
