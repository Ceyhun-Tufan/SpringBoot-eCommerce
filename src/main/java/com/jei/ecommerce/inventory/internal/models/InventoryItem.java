package com.jei.ecommerce.inventory.internal.models;

import com.jei.ecommerce.shared.models.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "inventory_items")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InventoryItem extends AuditableEntity {

  @Id
  @Column(name = "sku_id", nullable = false, updatable = false)
  private UUID skuId;

  @Column(name = "available_qty", nullable = false)
  private int availableQty;

  @Column(name = "reserved_qty", nullable = false)
  private int reservedQty;

  @Version
  @Column(name = "version", nullable = false)
  private Long version;

  private InventoryItem(UUID skuId, int availableQty, int reservedQty) {
    this.skuId = Objects.requireNonNull(skuId, "skuId must not be null");
    if (availableQty < 0 || reservedQty < 0) {
      throw new IllegalArgumentException("Inventory quantities must not be negative");
    }
    this.availableQty = availableQty;
    this.reservedQty = reservedQty;
  }

  public static InventoryItem initialize(UUID skuId, int initialAvailableQty) {
    return new InventoryItem(skuId, initialAvailableQty, 0);
  }
}
