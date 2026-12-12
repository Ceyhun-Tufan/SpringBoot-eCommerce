package com.jei.ecommerce.order.internal.services;

import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.order.api.OrderCancelledEvent;
import com.jei.ecommerce.order.api.OrderPaidEvent;
import com.jei.ecommerce.order.api.OrderPort;
import com.jei.ecommerce.order.api.OrderSummary;
import com.jei.ecommerce.order.internal.models.Order;
import com.jei.ecommerce.order.internal.models.OrderStatus;
import com.jei.ecommerce.order.internal.models.OrderSummaryView;
import com.jei.ecommerce.order.internal.models.OrderView;
import com.jei.ecommerce.order.internal.repositories.OrderRepository;
import com.jei.ecommerce.shared.exceptions.ResourceNotFoundException;
import com.jei.ecommerce.shared.metrics.BusinessMetrics;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import com.jei.ecommerce.shared.security.OwnershipGuard;
import com.jei.ecommerce.shared.utils.CursorCodec;
import com.jei.ecommerce.shared.web.CursorPage;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService implements OrderPort {

  public static final int DEFAULT_PAGE_LIMIT = 20;
  public static final int MAX_PAGE_LIMIT = 50;

  private final OrderRepository orderRepository;
  private final InventoryPort inventoryPort;
  private final ApplicationEventPublisher eventPublisher;
  private final BusinessMetrics businessMetrics;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true)
  public Optional<OrderSummary> findOrderSummary(UUID orderId) {
    if (orderId == null) {
      return Optional.empty();
    }
    return orderRepository
        .findById(orderId)
        .map(
            order ->
                new OrderSummary(
                    order.getId(),
                    order.getUserId(),
                    order.getStatus().name(),
                    order.getTotalMinor(),
                    order.getCurrency(),
                    order.getCreatedAt()));
  }

  @Override
  @Transactional
  public void markOrderPaid(UUID orderId) {
    Objects.requireNonNull(orderId, "orderId must not be null");
    Order order =
        orderRepository
            .findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    if (order.getStatus() == OrderStatus.PAID) {
      return;
    }
    order.markPaid();
    orderRepository.saveAndFlush(order);
    eventPublisher.publishEvent(
        new OrderPaidEvent(
            order.getId(),
            order.getUserId(),
            order.getTotalMinor(),
            order.getCurrency(),
            Instant.now(clock)));
  }

  @Override
  @Transactional
  public void markOrderCancelled(UUID orderId, String reason) {
    Objects.requireNonNull(orderId, "orderId must not be null");
    Order order =
        orderRepository
            .findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    if (order.getStatus() == OrderStatus.CANCELLED) {
      return;
    }
    order.cancel(reason);
    orderRepository.saveAndFlush(order);
    inventoryPort.releaseReservation(orderId);
    eventPublisher.publishEvent(
        new OrderCancelledEvent(
            order.getId(), order.getUserId(), order.getCancellationReason(), Instant.now(clock)));
    businessMetrics.recordOrderCancelled("payment_or_system");
  }

  @Transactional(readOnly = true)
  public CursorPage<OrderSummaryView> listUserOrders(
      AuthPrincipal principal, String cursor, Integer rawLimit) {
    Objects.requireNonNull(principal, "principal must not be null");
    int limit = normalizeLimit(rawLimit);
    PageRequest pageRequest = PageRequest.of(0, limit + 1);

    List<Order> fetched;
    if (cursor == null || cursor.isBlank()) {
      fetched = orderRepository.findFirstPageByUserId(principal.userId(), pageRequest);
    } else {
      DecodedCursor decoded = decodeCursor(cursor);
      fetched =
          orderRepository.findNextPageByUserId(
              principal.userId(), decoded.createdAt(), decoded.id(), pageRequest);
    }

    boolean hasNext = fetched.size() > limit;
    List<Order> pageOrders = hasNext ? fetched.subList(0, limit) : fetched;
    String nextCursor =
        hasNext && !pageOrders.isEmpty() ? encodeCursor(pageOrders.getLast()) : null;

    List<OrderSummaryView> views = pageOrders.stream().map(OrderSummaryView::from).toList();
    return CursorPage.of(views, nextCursor, limit);
  }

  @Transactional(readOnly = true)
  public OrderView getOrder(AuthPrincipal principal, UUID orderId) {
    Order order =
        orderRepository
            .findWithItemsById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    OwnershipGuard.requireOwnerOrAdmin(principal, order.getUserId());
    return OrderView.from(order);
  }

  @Transactional
  public OrderView cancelOrder(AuthPrincipal principal, UUID orderId, String reason) {
    Order order =
        orderRepository
            .findWithItemsById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    OwnershipGuard.requireOwnerOrAdmin(principal, order.getUserId());

    order.cancel(reason);
    Order saved = orderRepository.saveAndFlush(order);
    inventoryPort.releaseReservation(orderId);
    eventPublisher.publishEvent(
        new OrderCancelledEvent(
            saved.getId(), saved.getUserId(), saved.getCancellationReason(), Instant.now(clock)));
    businessMetrics.recordOrderCancelled("customer_or_admin");
    return OrderView.from(saved);
  }

  @Transactional
  public void cancelIfPendingPaymentOnExpiry(UUID orderId) {
    Optional<Order> maybeOrder = orderRepository.findById(orderId);
    if (maybeOrder.isEmpty()) {
      return;
    }
    Order order = maybeOrder.get();
    if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
      return;
    }
    order.cancel("RESERVATION_EXPIRED");
    orderRepository.saveAndFlush(order);
    eventPublisher.publishEvent(
        new OrderCancelledEvent(
            order.getId(), order.getUserId(), order.getCancellationReason(), Instant.now(clock)));
    businessMetrics.recordOrderCancelled("reservation_expired");
  }

  private static int normalizeLimit(Integer rawLimit) {
    if (rawLimit == null) {
      return DEFAULT_PAGE_LIMIT;
    }
    if (rawLimit < 1 || rawLimit > MAX_PAGE_LIMIT) {
      throw new IllegalArgumentException(
          "limit must be between 1 and %d".formatted(MAX_PAGE_LIMIT));
    }
    return rawLimit;
  }

  private static String encodeCursor(Order order) {
    return CursorCodec.encode(order.getCreatedAt().toString() + "|" + order.getId());
  }

  private static DecodedCursor decodeCursor(String cursor) {
    String raw = CursorCodec.decode(cursor);
    if (raw == null) {
      throw new IllegalArgumentException("Invalid pagination cursor");
    }
    String[] parts = raw.split("\\|", 2);
    if (parts.length != 2) {
      throw new IllegalArgumentException("Invalid pagination cursor format");
    }
    try {
      return new DecodedCursor(Instant.parse(parts[0]), UUID.fromString(parts[1]));
    } catch (DateTimeParseException | IllegalArgumentException ex) {
      throw new IllegalArgumentException("Invalid pagination cursor payload", ex);
    }
  }

  private record DecodedCursor(Instant createdAt, UUID id) {}
}
