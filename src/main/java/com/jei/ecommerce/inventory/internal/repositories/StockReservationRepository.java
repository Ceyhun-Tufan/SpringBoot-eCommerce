package com.jei.ecommerce.inventory.internal.repositories;

import com.jei.ecommerce.inventory.internal.models.ReservationStatus;
import com.jei.ecommerce.inventory.internal.models.StockReservation;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {

  boolean existsByOrderId(UUID orderId);

  List<StockReservation> findAllByOrderIdOrderBySkuIdAsc(UUID orderId);

  @Query(
      """
      SELECT DISTINCT r.orderId
      FROM StockReservation r
      WHERE r.status = com.jei.ecommerce.inventory.internal.models.ReservationStatus.ACTIVE
        AND r.expiresAt <= :now
      """)
  List<UUID> findExpiredOrderIds(@Param("now") Instant now, Pageable pageable);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      """
      UPDATE StockReservation r
      SET r.status = :targetStatus,
          r.updatedAt = :now
      WHERE r.id = :id
        AND r.status = com.jei.ecommerce.inventory.internal.models.ReservationStatus.ACTIVE
      """)
  int transitionFromActive(
      @Param("id") UUID id,
      @Param("targetStatus") ReservationStatus targetStatus,
      @Param("now") Instant now);
}
