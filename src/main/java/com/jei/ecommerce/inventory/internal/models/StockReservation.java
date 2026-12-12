package com.jei.ecommerce.inventory.internal.models;

import com.jei.ecommerce.shared.models.AuditableEntity;
import com.jei.ecommerce.shared.utils.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "stock_reservations")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockReservation extends AuditableEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @Column(name = "order_id", nullable = false, updatable = false)
  private UUID orderId;

  @Column(name = "sku_id", nullable = false, updatable = false)
  private UUID skuId;

  @Column(name = "quantity", nullable = false, updatable = false)
  private int quantity;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 20)
  private ReservationStatus status;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  private StockReservation(UUID id, UUID orderId, UUID skuId, int quantity, Instant expiresAt) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.orderId = Objects.requireNonNull(orderId, "orderId must not be null");
    this.skuId = Objects.requireNonNull(skuId, "skuId must not be null");
    if (quantity <= 0) {
      throw new IllegalArgumentException("reservation quantity must be positive");
    }
    this.quantity = quantity;
    this.status = ReservationStatus.ACTIVE;
    this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
  }

  public static StockReservation createActive(
      UUID orderId, UUID skuId, int quantity, Instant expiresAt) {
    return new StockReservation(UuidV7Generator.next(), orderId, skuId, quantity, expiresAt);
  }
}
