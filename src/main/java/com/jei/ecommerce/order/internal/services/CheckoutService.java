package com.jei.ecommerce.order.internal.services;

import com.jei.ecommerce.cart.api.CartLineItem;
import com.jei.ecommerce.cart.api.CartPort;
import com.jei.ecommerce.cart.api.CartSnapshot;
import com.jei.ecommerce.catalog.api.CatalogQueryPort;
import com.jei.ecommerce.catalog.api.SkuSnapshot;
import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.inventory.api.ReservationLine;
import com.jei.ecommerce.order.api.OrderPlacedEvent;
import com.jei.ecommerce.order.internal.exceptions.EmptyCartCheckoutException;
import com.jei.ecommerce.order.internal.exceptions.OrderCurrencyMismatchException;
import com.jei.ecommerce.order.internal.exceptions.OrderItemUnavailableException;
import com.jei.ecommerce.order.internal.models.Order;
import com.jei.ecommerce.order.internal.models.OrderView;
import com.jei.ecommerce.order.internal.models.ShippingAddress;
import com.jei.ecommerce.order.internal.repositories.OrderRepository;
import com.jei.ecommerce.shared.idempotency.IdempotencyResult;
import com.jei.ecommerce.shared.idempotency.IdempotencyService;
import com.jei.ecommerce.shared.metrics.BusinessMetrics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Slf4j
@Service
@RequiredArgsConstructor
public class CheckoutService {

  public static final String CHECKOUT_IDEMPOTENCY_SCOPE = "POST:/api/v1/orders";
  public static final Duration RESERVATION_TTL = Duration.ofMinutes(15);
  public static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);

  private final IdempotencyService idempotencyService;
  private final CartPort cartPort;
  private final CatalogQueryPort catalogQueryPort;
  private final InventoryPort inventoryPort;
  private final OrderRepository orderRepository;
  private final ApplicationEventPublisher eventPublisher;
  private final BusinessMetrics businessMetrics;
  private final Clock clock;

  @Transactional
  public IdempotencyResult<OrderView> placeOrder(
      UUID userId, String idempotencyKey, ShippingAddress shippingAddress) {
    Objects.requireNonNull(userId, "userId must not be null");
    Objects.requireNonNull(shippingAddress, "shippingAddress must not be null");

    return idempotencyService.executeInTransaction(
        CHECKOUT_IDEMPOTENCY_SCOPE,
        userId,
        idempotencyKey,
        shippingAddress,
        HttpStatus.CREATED.value(),
        IDEMPOTENCY_TTL,
        OrderView.class,
        () -> executeCheckout(userId, shippingAddress));
  }

  private OrderView executeCheckout(UUID userId, ShippingAddress shippingAddress) {
    CartSnapshot cart = cartPort.getUserCart(userId);
    if (cart == null || cart.isEmpty()) {
      throw new EmptyCartCheckoutException();
    }

    List<UUID> skuIds = cart.items().stream().map(CartLineItem::skuId).toList();
    Map<UUID, SkuSnapshot> skusById = catalogQueryPort.findSkusByIds(skuIds);

    String currency = null;
    List<ResolvedLine> resolvedLines = new ArrayList<>(cart.items().size());
    for (CartLineItem line : cart.items()) {
      SkuSnapshot sku = skusById.get(line.skuId());
      if (sku == null) {
        throw new OrderItemUnavailableException(line.skuId(), "SKU does not exist");
      }
      if (!sku.purchasable()) {
        throw new OrderItemUnavailableException(line.skuId(), "SKU is currently inactive");
      }
      String skuCurrency = sku.price().currency();
      if (currency == null) {
        currency = skuCurrency;
      } else if (!currency.equals(skuCurrency)) {
        throw new OrderCurrencyMismatchException(currency, skuCurrency);
      }
      resolvedLines.add(new ResolvedLine(sku, line.quantity()));
    }

    Order order = Order.createPending(userId, currency, shippingAddress);
    List<ReservationLine> reservationLines = new ArrayList<>(resolvedLines.size());
    for (ResolvedLine resolved : resolvedLines) {
      SkuSnapshot sku = resolved.sku();
      order.addItem(
          sku.skuId(),
          sku.productId(),
          sku.productName(),
          sku.skuCode(),
          sku.price().amountMinor(),
          resolved.quantity());
      reservationLines.add(new ReservationLine(sku.skuId(), resolved.quantity()));
    }

    // Atomic deadlock-free reservation inside the same PostgreSQL transaction.
    inventoryPort.reserveForOrder(order.getId(), reservationLines, RESERVATION_TTL);

    Order saved = orderRepository.saveAndFlush(order);

    // Persisted to Spring Modulith's transactional outbox in the same commit.
    eventPublisher.publishEvent(
        new OrderPlacedEvent(
            saved.getId(),
            saved.getUserId(),
            saved.getTotalMinor(),
            saved.getCurrency(),
            Instant.now(clock)));

    businessMetrics.recordOrderPlaced(saved.getCurrency());
    scheduleCartClearAfterCommit(userId);
    return OrderView.from(saved);
  }

  private void scheduleCartClearAfterCommit(UUID userId) {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              clearCartSafely(userId);
            }
          });
    } else {
      clearCartSafely(userId);
    }
  }

  private void clearCartSafely(UUID userId) {
    try {
      cartPort.clearUserCart(userId);
    } catch (RuntimeException ex) {
      log.warn("Failed to clear Redis cart for user {} after order commit", userId, ex);
    }
  }

  private record ResolvedLine(SkuSnapshot sku, int quantity) {}
}
