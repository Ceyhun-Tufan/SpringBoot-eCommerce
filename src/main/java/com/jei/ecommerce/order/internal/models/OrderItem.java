package com.jei.ecommerce.order.internal.models;

import com.jei.ecommerce.shared.utils.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "order_items")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderItem {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "order_id", nullable = false, updatable = false)
  private Order order;

  @Column(name = "sku_id", nullable = false, updatable = false)
  private UUID skuId;

  @Column(name = "product_id", nullable = false, updatable = false)
  private UUID productId;

  @Column(name = "product_name_snapshot", nullable = false, updatable = false, columnDefinition = "text")
  private String productNameSnapshot;

  @Column(name = "sku_code_snapshot", nullable = false, updatable = false, columnDefinition = "text")
  private String skuCodeSnapshot;

  @Column(name = "unit_price_minor", nullable = false, updatable = false)
  private long unitPriceMinor;

  @Column(name = "quantity", nullable = false, updatable = false)
  private int quantity;

  @Column(name = "line_total_minor", nullable = false, updatable = false)
  private long lineTotalMinor;

  private OrderItem(
      UUID id,
      Order order,
      UUID skuId,
      UUID productId,
      String productNameSnapshot,
      String skuCodeSnapshot,
      long unitPriceMinor,
      int quantity) {
    if (unitPriceMinor < 0) {
      throw new IllegalArgumentException("unitPriceMinor must not be negative");
    }
    if (quantity <= 0) {
      throw new IllegalArgumentException("quantity must be positive");
    }
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.order = Objects.requireNonNull(order, "order must not be null");
    this.skuId = Objects.requireNonNull(skuId, "skuId must not be null");
    this.productId = Objects.requireNonNull(productId, "productId must not be null");
    this.productNameSnapshot =
        Objects.requireNonNull(productNameSnapshot, "productNameSnapshot must not be null");
    this.skuCodeSnapshot =
        Objects.requireNonNull(skuCodeSnapshot, "skuCodeSnapshot must not be null");
    this.unitPriceMinor = unitPriceMinor;
    this.quantity = quantity;
    this.lineTotalMinor = Math.multiplyExact(unitPriceMinor, quantity);
  }

  public static OrderItem create(
      Order order,
      UUID skuId,
      UUID productId,
      String productNameSnapshot,
      String skuCodeSnapshot,
      long unitPriceMinor,
      int quantity) {
    return new OrderItem(
        UuidV7Generator.next(),
        order,
        skuId,
        productId,
        productNameSnapshot,
        skuCodeSnapshot,
        unitPriceMinor,
        quantity);
  }
}
