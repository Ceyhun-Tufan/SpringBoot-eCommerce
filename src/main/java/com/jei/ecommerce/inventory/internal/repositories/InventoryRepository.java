package com.jei.ecommerce.inventory.internal.repositories;

import com.jei.ecommerce.inventory.internal.models.InventoryItem;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryRepository extends JpaRepository<InventoryItem, UUID> {

  List<InventoryItem> findAllBySkuIdIn(Collection<UUID> skuIds);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      """
      UPDATE InventoryItem i
      SET i.availableQty = i.availableQty - :quantity,
          i.reservedQty = i.reservedQty + :quantity,
          i.version = i.version + 1,
          i.updatedAt = :now
      WHERE i.skuId = :skuId AND i.availableQty >= :quantity
      """)
  int reserveAtomically(
      @Param("skuId") UUID skuId, @Param("quantity") int quantity, @Param("now") Instant now);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      """
      UPDATE InventoryItem i
      SET i.reservedQty = i.reservedQty - :quantity,
          i.version = i.version + 1,
          i.updatedAt = :now
      WHERE i.skuId = :skuId AND i.reservedQty >= :quantity
      """)
  int commitReservedAtomically(
      @Param("skuId") UUID skuId, @Param("quantity") int quantity, @Param("now") Instant now);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      """
      UPDATE InventoryItem i
      SET i.availableQty = i.availableQty + :quantity,
          i.reservedQty = i.reservedQty - :quantity,
          i.version = i.version + 1,
          i.updatedAt = :now
      WHERE i.skuId = :skuId AND i.reservedQty >= :quantity
      """)
  int releaseReservedAtomically(
      @Param("skuId") UUID skuId, @Param("quantity") int quantity, @Param("now") Instant now);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO inventory_items (sku_id, available_qty, reserved_qty, version, created_at, updated_at)
          VALUES (:skuId, 0, 0, 0, :now, :now)
          ON CONFLICT (sku_id) DO NOTHING
          """,
      nativeQuery = true)
  int initializeIfAbsent(@Param("skuId") UUID skuId, @Param("now") Instant now);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO inventory_items (sku_id, available_qty, reserved_qty, version, created_at, updated_at)
          VALUES (:skuId, :delta, 0, 0, :now, :now)
          ON CONFLICT (sku_id) DO UPDATE
          SET available_qty = inventory_items.available_qty + EXCLUDED.available_qty,
              version = inventory_items.version + 1,
              updated_at = EXCLUDED.updated_at
          """,
      nativeQuery = true)
  int upsertRestockAtomically(
      @Param("skuId") UUID skuId, @Param("delta") int delta, @Param("now") Instant now);
}
