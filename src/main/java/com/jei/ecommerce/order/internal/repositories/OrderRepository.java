package com.jei.ecommerce.order.internal.repositories;

import com.jei.ecommerce.order.internal.models.Order;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, UUID> {

  @EntityGraph(attributePaths = "items")
  Optional<Order> findWithItemsById(UUID id);

  @Query(
      """
      SELECT o
      FROM Order o
      WHERE o.userId = :userId
      ORDER BY o.createdAt DESC, o.id DESC
      """)
  List<Order> findFirstPageByUserId(@Param("userId") UUID userId, Pageable pageable);

  @Query(
      """
      SELECT o
      FROM Order o
      WHERE o.userId = :userId
        AND (o.createdAt < :cursorCreatedAt
             OR (o.createdAt = :cursorCreatedAt AND o.id < :cursorId))
      ORDER BY o.createdAt DESC, o.id DESC
      """)
  List<Order> findNextPageByUserId(
      @Param("userId") UUID userId,
      @Param("cursorCreatedAt") Instant cursorCreatedAt,
      @Param("cursorId") UUID cursorId,
      Pageable pageable);
}
