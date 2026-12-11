package com.jei.ecommerce.catalog.internal.models;

import com.jei.ecommerce.shared.models.AuditableEntity;
import com.jei.ecommerce.shared.models.Money;
import com.jei.ecommerce.shared.utils.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "skus")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Sku extends AuditableEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "product_id", nullable = false, updatable = false)
  private Product product;

  @Column(name = "sku_code", nullable = false, unique = true, length = 64)
  private String skuCode;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "attributes", nullable = false, columnDefinition = "jsonb")
  private Map<String, String> attributes = new LinkedHashMap<>();

  @Column(name = "price_minor", nullable = false)
  private long priceMinor;

  @Column(name = "currency", nullable = false, length = 3)
  private String currency;

  @Column(name = "active", nullable = false)
  private boolean active;

  private Sku(
      UUID id,
      Product product,
      String skuCode,
      Money price,
      Map<String, String> attributes,
      boolean active) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.product = Objects.requireNonNull(product, "product must not be null");
    this.skuCode = normalizeSkuCode(skuCode);
    applyPrice(price);
    this.attributes = attributes == null ? new LinkedHashMap<>() : new LinkedHashMap<>(attributes);
    this.active = active;
  }

  public static Sku create(
      Product product,
      String skuCode,
      Money price,
      Map<String, String> attributes,
      boolean active) {
    return new Sku(UuidV7Generator.next(), product, skuCode, price, attributes, active);
  }

  public Money price() {
    return Money.ofMinor(priceMinor, currency);
  }

  public Map<String, String> getAttributes() {
    return Collections.unmodifiableMap(attributes);
  }

  public void update(Money newPrice, Map<String, String> newAttributes, Boolean active) {
    if (newPrice != null) {
      applyPrice(newPrice);
    }
    if (newAttributes != null) {
      this.attributes = new LinkedHashMap<>(newAttributes);
    }
    if (active != null) {
      this.active = active;
    }
  }

  public boolean isPurchasable() {
    return active && product.isActive();
  }

  private void applyPrice(Money price) {
    Objects.requireNonNull(price, "price must not be null");
    if (price.isNegative()) {
      throw new IllegalArgumentException("SKU price must not be negative");
    }
    this.priceMinor = price.amountMinor();
    this.currency = price.currency();
  }

  public static String normalizeSkuCode(String rawSkuCode) {
    Objects.requireNonNull(rawSkuCode, "skuCode must not be null");
    String normalized = rawSkuCode.trim().toUpperCase(Locale.ROOT);
    if (normalized.isEmpty()) {
      throw new IllegalArgumentException("skuCode must not be blank");
    }
    return normalized;
  }
}
