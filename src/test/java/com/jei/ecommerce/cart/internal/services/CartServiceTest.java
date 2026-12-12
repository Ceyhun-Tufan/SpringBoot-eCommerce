package com.jei.ecommerce.cart.internal.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jei.ecommerce.cart.api.CartSnapshot;
import com.jei.ecommerce.cart.internal.exceptions.CartLimitExceededException;
import com.jei.ecommerce.cart.internal.models.CartOwner;
import com.jei.ecommerce.cart.internal.models.CartView;
import com.jei.ecommerce.cart.internal.repositories.RedisCartRepository;
import com.jei.ecommerce.catalog.api.CatalogQueryPort;
import com.jei.ecommerce.catalog.api.SkuSnapshot;
import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.inventory.api.StockSnapshot;
import com.jei.ecommerce.shared.exceptions.BusinessRuleException;
import com.jei.ecommerce.shared.exceptions.ResourceNotFoundException;
import com.jei.ecommerce.shared.models.Money;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

  @Mock private RedisCartRepository cartRepository;
  @Mock private CatalogQueryPort catalogQueryPort;
  @Mock private InventoryPort inventoryPort;

  private CartService cartService;

  @BeforeEach
  void setUp() {
    cartService = new CartService(cartRepository, catalogQueryPort, inventoryPort);
  }

  @Test
  void cartOwnerRejectsWeakOrUnsafeGuestTokens() {
    assertThatThrownBy(() -> CartOwner.guest("short"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> CartOwner.guest("contains:colon:injection_123456"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(CartOwner.guest("guest_token_0123456789").isUser()).isFalse();
  }

  @Test
  void setItemQuantityRejectsExceedingMaxLineQuantity() {
    CartOwner owner = CartOwner.user(UUID.randomUUID());

    assertThatThrownBy(() -> cartService.setItemQuantity(owner, UUID.randomUUID(), 100))
        .isInstanceOf(CartLimitExceededException.class);
    verify(cartRepository, never()).putItem(any(), any(), eq(100));
  }

  @Test
  void setItemQuantityRemovesItemWhenQuantityIsZero() {
    CartOwner owner = CartOwner.user(UUID.randomUUID());
    UUID skuId = UUID.randomUUID();
    when(cartRepository.findItems(owner)).thenReturn(Map.of());

    CartView view = cartService.setItemQuantity(owner, skuId, 0);

    verify(cartRepository).removeItem(owner, skuId);
    assertThat(view.items()).isEmpty();
  }

  @Test
  void setItemQuantityRejectsMissingOrInactiveSku() {
    CartOwner owner = CartOwner.user(UUID.randomUUID());
    UUID missingSkuId = UUID.randomUUID();
    when(catalogQueryPort.findSkuById(missingSkuId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> cartService.setItemQuantity(owner, missingSkuId, 1))
        .isInstanceOf(ResourceNotFoundException.class);

    UUID inactiveSkuId = UUID.randomUUID();
    when(catalogQueryPort.findSkuById(inactiveSkuId))
        .thenReturn(Optional.of(skuSnapshot(inactiveSkuId, "INACTIVE-1", 5000L, false)));

    assertThatThrownBy(() -> cartService.setItemQuantity(owner, inactiveSkuId, 1))
        .isInstanceOf(BusinessRuleException.class);
  }

  @Test
  void setItemQuantityRejectsWhenDistinctItemCapIsReached() {
    CartOwner owner = CartOwner.user(UUID.randomUUID());
    UUID newSkuId = UUID.randomUUID();
    when(catalogQueryPort.findSkuById(newSkuId))
        .thenReturn(Optional.of(skuSnapshot(newSkuId, "NEW-SKU", 1000L, true)));

    Map<UUID, Integer> fullCart = new LinkedHashMap<>();
    for (int i = 0; i < CartService.MAX_DISTINCT_ITEMS; i++) {
      fullCart.put(UUID.randomUUID(), 1);
    }
    when(cartRepository.findItems(owner)).thenReturn(fullCart);

    assertThatThrownBy(() -> cartService.setItemQuantity(owner, newSkuId, 1))
        .isInstanceOf(CartLimitExceededException.class);
  }

  @Test
  void getCartViewFlagsInactiveOutOfStockAndMissingSkusWithoutFailing() {
    CartOwner owner = CartOwner.user(UUID.randomUUID());
    UUID okSku = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID lowStockSku = UUID.fromString("00000000-0000-0000-0000-000000000002");
    UUID inactiveSku = UUID.fromString("00000000-0000-0000-0000-000000000003");
    UUID missingSku = UUID.fromString("00000000-0000-0000-0000-000000000004");

    when(cartRepository.findItems(owner))
        .thenReturn(Map.of(okSku, 2, lowStockSku, 5, inactiveSku, 1, missingSku, 1));
    when(catalogQueryPort.findSkusByIds(anyCollection()))
        .thenReturn(
            Map.of(
                okSku, skuSnapshot(okSku, "OK-1", 1000L, true),
                lowStockSku, skuSnapshot(lowStockSku, "LOW-1", 2000L, true),
                inactiveSku, skuSnapshot(inactiveSku, "OFF-1", 3000L, false)));
    when(inventoryPort.findStockBySkuIds(anyCollection()))
        .thenReturn(
            Map.of(
                okSku, StockSnapshot.of(okSku, 10, 0),
                lowStockSku, StockSnapshot.of(lowStockSku, 2, 0),
                inactiveSku, StockSnapshot.of(inactiveSku, 10, 0)));

    CartView view = cartService.getCartView(owner);

    assertThat(view.hasUnavailableItems()).isTrue();
    assertThat(view.currency()).isEqualTo("USD");
    // Subtotal includes active SKUs (2*1000 + 5*2000 = 12000), excludes inactive/missing
    assertThat(view.subtotalMinor()).isEqualTo(12000L);
    assertThat(view.items()).hasSize(4);
    assertThat(view.items().get(0).unavailableReason()).isNull();
    assertThat(view.items().get(1).unavailableReason()).isEqualTo("INSUFFICIENT_STOCK");
    assertThat(view.items().get(2).unavailableReason()).isEqualTo("SKU_INACTIVE");
    assertThat(view.items().get(3).unavailableReason()).isEqualTo("SKU_NOT_FOUND");
  }

  @Test
  @SuppressWarnings("unchecked")
  void mergeGuestCartCombinesQuantitiesWithCapAndDeletesGuestCart() {
    UUID userId = UUID.randomUUID();
    String guestToken = "guest_merge_token_123456";
    CartOwner userOwner = CartOwner.user(userId);
    CartOwner guestOwner = CartOwner.guest(guestToken);
    UUID sharedSku = UUID.randomUUID();
    UUID guestOnlySku = UUID.randomUUID();

    when(cartRepository.findItems(guestOwner))
        .thenReturn(Map.of(sharedSku, 60, guestOnlySku, 3));
    when(cartRepository.findItems(userOwner))
        .thenReturn(Map.of(sharedSku, 50), Map.of(sharedSku, 99, guestOnlySku, 3));
    when(catalogQueryPort.findSkusByIds(anyCollection()))
        .thenReturn(
            Map.of(
                sharedSku, skuSnapshot(sharedSku, "SHARED", 100L, true),
                guestOnlySku, skuSnapshot(guestOnlySku, "GUEST", 200L, true)));
    when(inventoryPort.findStockBySkuIds(anyCollection()))
        .thenReturn(
            Map.of(
                sharedSku, StockSnapshot.of(sharedSku, 200, 0),
                guestOnlySku, StockSnapshot.of(guestOnlySku, 200, 0)));

    CartView mergedView = cartService.mergeGuestCartIntoUser(userId, guestToken);

    ArgumentCaptor<Map<UUID, Integer>> captor = ArgumentCaptor.forClass(Map.class);
    verify(cartRepository).putAllItems(eq(userOwner), captor.capture());
    assertThat(captor.getValue()).containsEntry(sharedSku, 99).containsEntry(guestOnlySku, 3);
    verify(cartRepository).clear(guestOwner);
    assertThat(mergedView.totalItemCount()).isEqualTo(102);
  }

  @Test
  void cartPortExposesUserSnapshotAndClearsCart() {
    UUID userId = UUID.randomUUID();
    UUID skuId = UUID.randomUUID();
    CartOwner userOwner = CartOwner.user(userId);
    when(cartRepository.findItems(userOwner)).thenReturn(Map.of(skuId, 4));

    CartSnapshot snapshot = cartService.getUserCart(userId);
    assertThat(snapshot.userId()).isEqualTo(userId);
    assertThat(snapshot.items()).hasSize(1);
    assertThat(snapshot.items().getFirst().quantity()).isEqualTo(4);

    cartService.clearUserCart(userId);
    verify(cartRepository).clear(userOwner);
  }

  private static SkuSnapshot skuSnapshot(
      UUID skuId, String skuCode, long priceMinor, boolean purchasable) {
    return new SkuSnapshot(
        skuId,
        UUID.randomUUID(),
        "test-product",
        "Test Product",
        skuCode,
        Money.ofMinor(priceMinor, "USD"),
        Map.of("color", "black"),
        purchasable);
  }
}
