package com.jei.ecommerce.order.internal.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jei.ecommerce.cart.api.CartLineItem;
import com.jei.ecommerce.cart.api.CartPort;
import com.jei.ecommerce.cart.api.CartSnapshot;
import com.jei.ecommerce.catalog.api.CatalogQueryPort;
import com.jei.ecommerce.catalog.api.SkuSnapshot;
import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.order.api.OrderPlacedEvent;
import com.jei.ecommerce.order.internal.exceptions.EmptyCartCheckoutException;
import com.jei.ecommerce.order.internal.exceptions.OrderCurrencyMismatchException;
import com.jei.ecommerce.order.internal.exceptions.OrderItemUnavailableException;
import com.jei.ecommerce.order.internal.models.Order;
import com.jei.ecommerce.order.internal.models.OrderStatus;
import com.jei.ecommerce.order.internal.models.OrderView;
import com.jei.ecommerce.order.internal.models.ShippingAddress;
import com.jei.ecommerce.order.internal.repositories.OrderRepository;
import com.jei.ecommerce.shared.idempotency.IdempotencyResult;
import com.jei.ecommerce.shared.idempotency.IdempotencyService;
import com.jei.ecommerce.shared.metrics.BusinessMetrics;
import com.jei.ecommerce.shared.models.Money;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class CheckoutServiceTest {

  private static final ShippingAddress ADDRESS =
      new ShippingAddress("Grace Hopper", "1 Navy Way", null, "Arlington", "VA", "22201", "US");

  @Mock private IdempotencyService idempotencyService;
  @Mock private CartPort cartPort;
  @Mock private CatalogQueryPort catalogQueryPort;
  @Mock private InventoryPort inventoryPort;
  @Mock private OrderRepository orderRepository;
  @Mock private ApplicationEventPublisher eventPublisher;

  private final Clock clock = Clock.fixed(Instant.parse("2026-12-12T03:00:00Z"), ZoneOffset.UTC);
  private CheckoutService checkoutService;

  @BeforeEach
  void setUp() {
    checkoutService =
        new CheckoutService(
            idempotencyService,
            cartPort,
            catalogQueryPort,
            inventoryPort,
            orderRepository,
            eventPublisher,
            BusinessMetrics.noop(),
            clock);
    stubIdempotencyPassthrough();
  }

  @Test
  void rejectsEmptyCartCheckout() {
    UUID userId = UUID.randomUUID();
    when(cartPort.getUserCart(userId)).thenReturn(new CartSnapshot(userId, List.of()));

    assertThatThrownBy(() -> checkoutService.placeOrder(userId, "key-1", ADDRESS))
        .isInstanceOf(EmptyCartCheckoutException.class);
    verify(inventoryPort, never()).reserveForOrder(any(), any(), any());
  }

  @Test
  void rejectsInactiveSkuInCart() {
    UUID userId = UUID.randomUUID();
    UUID skuId = UUID.randomUUID();
    when(cartPort.getUserCart(userId))
        .thenReturn(new CartSnapshot(userId, List.of(new CartLineItem(skuId, 2))));
    when(catalogQueryPort.findSkusByIds(anyCollection()))
        .thenReturn(Map.of(skuId, sku(skuId, "INACTIVE", 1000L, "USD", false)));

    assertThatThrownBy(() -> checkoutService.placeOrder(userId, "key-2", ADDRESS))
        .isInstanceOf(OrderItemUnavailableException.class);
    verify(inventoryPort, never()).reserveForOrder(any(), any(), any());
  }

  @Test
  void rejectsMixedCurrencyCart() {
    UUID userId = UUID.randomUUID();
    UUID usdSku = UUID.randomUUID();
    UUID eurSku = UUID.randomUUID();
    when(cartPort.getUserCart(userId))
        .thenReturn(
            new CartSnapshot(
                userId, List.of(new CartLineItem(usdSku, 1), new CartLineItem(eurSku, 1))));
    when(catalogQueryPort.findSkusByIds(anyCollection()))
        .thenReturn(
            Map.of(
                usdSku, sku(usdSku, "SKU-USD", 1000L, "USD", true),
                eurSku, sku(eurSku, "SKU-EUR", 1000L, "EUR", true)));

    assertThatThrownBy(() -> checkoutService.placeOrder(userId, "key-3", ADDRESS))
        .isInstanceOf(OrderCurrencyMismatchException.class);
    verify(inventoryPort, never()).reserveForOrder(any(), any(), any());
  }

  @Test
  void reservesInventoryPersistsOrderPublishesEventAndClearsCart() {
    UUID userId = UUID.randomUUID();
    UUID skuId = UUID.randomUUID();
    when(cartPort.getUserCart(userId))
        .thenReturn(new CartSnapshot(userId, List.of(new CartLineItem(skuId, 3))));
    when(catalogQueryPort.findSkusByIds(anyCollection()))
        .thenReturn(Map.of(skuId, sku(skuId, "KB-PRO", 12500L, "USD", true)));
    when(orderRepository.saveAndFlush(any(Order.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    IdempotencyResult<OrderView> result = checkoutService.placeOrder(userId, "key-4", ADDRESS);

    assertThat(result.replayed()).isFalse();
    assertThat(result.body().status()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    assertThat(result.body().totalMinor()).isEqualTo(37500L);
    assertThat(result.body().items()).hasSize(1);

    verify(inventoryPort)
        .reserveForOrder(eq(result.body().id()), any(), eq(CheckoutService.RESERVATION_TTL));
    verify(cartPort).clearUserCart(userId);

    ArgumentCaptor<OrderPlacedEvent> eventCaptor = ArgumentCaptor.forClass(OrderPlacedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().orderId()).isEqualTo(result.body().id());
    assertThat(eventCaptor.getValue().totalMinor()).isEqualTo(37500L);
  }

  @SuppressWarnings("unchecked")
  private void stubIdempotencyPassthrough() {
    when(idempotencyService.executeInTransaction(
            anyString(), any(), anyString(), any(), anyInt(), any(), eq(OrderView.class), any()))
        .thenAnswer(
            invocation -> {
              Supplier<OrderView> supplier = invocation.getArgument(7);
              return new IdempotencyResult<>(201, supplier.get(), false);
            });
  }

  private static SkuSnapshot sku(
      UUID skuId, String code, long priceMinor, String currency, boolean purchasable) {
    return new SkuSnapshot(
        skuId,
        UUID.randomUUID(),
        "keyboard",
        "Mechanical Keyboard",
        code,
        Money.ofMinor(priceMinor, currency),
        Map.of(),
        purchasable);
  }
}
