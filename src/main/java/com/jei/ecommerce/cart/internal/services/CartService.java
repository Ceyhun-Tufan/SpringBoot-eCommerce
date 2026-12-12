package com.jei.ecommerce.cart.internal.services;

import com.jei.ecommerce.cart.api.CartLineItem;
import com.jei.ecommerce.cart.api.CartPort;
import com.jei.ecommerce.cart.api.CartSnapshot;
import com.jei.ecommerce.cart.internal.exceptions.CartLimitExceededException;
import com.jei.ecommerce.cart.internal.models.CartItemView;
import com.jei.ecommerce.cart.internal.models.CartOwner;
import com.jei.ecommerce.cart.internal.models.CartView;
import com.jei.ecommerce.cart.internal.repositories.RedisCartRepository;
import com.jei.ecommerce.catalog.api.CatalogQueryPort;
import com.jei.ecommerce.catalog.api.SkuSnapshot;
import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.inventory.api.StockSnapshot;
import com.jei.ecommerce.shared.exceptions.BusinessRuleException;
import com.jei.ecommerce.shared.exceptions.ResourceNotFoundException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CartService implements CartPort {

  public static final int MAX_DISTINCT_ITEMS = 50;
  public static final int MAX_LINE_QUANTITY = 99;

  private final RedisCartRepository cartRepository;
  private final CatalogQueryPort catalogQueryPort;
  private final InventoryPort inventoryPort;

  @Override
  public CartSnapshot getUserCart(UUID userId) {
    Map<UUID, Integer> raw = cartRepository.findItems(CartOwner.user(userId));
    List<CartLineItem> items =
        raw.entrySet().stream()
            .sorted(Map.Entry.comparingByKey(Comparator.comparing(UUID::toString)))
            .map(entry -> new CartLineItem(entry.getKey(), entry.getValue()))
            .toList();
    return new CartSnapshot(userId, items);
  }

  @Override
  public void clearUserCart(UUID userId) {
    cartRepository.clear(CartOwner.user(userId));
  }

  public CartView getCartView(CartOwner owner) {
    Map<UUID, Integer> rawItems = cartRepository.findItems(owner);
    if (rawItems.isEmpty()) {
      return new CartView(List.of(), 0, 0L, null, false);
    }

    Map<UUID, SkuSnapshot> skusById = catalogQueryPort.findSkusByIds(rawItems.keySet());
    Map<UUID, StockSnapshot> stockById = inventoryPort.findStockBySkuIds(rawItems.keySet());

    List<CartItemView> views = new ArrayList<>();
    int totalCount = 0;
    long subtotalMinor = 0L;
    String cartCurrency = null;
    boolean hasUnavailable = false;

    List<UUID> sortedSkuIds =
        rawItems.keySet().stream().sorted(Comparator.comparing(UUID::toString)).toList();

    for (UUID skuId : sortedSkuIds) {
      int quantity = rawItems.get(skuId);
      SkuSnapshot sku = skusById.get(skuId);
      StockSnapshot stock = stockById.get(skuId);
      int availableQty = stock != null ? stock.availableQty() : 0;

      if (sku == null) {
        hasUnavailable = true;
        views.add(
            new CartItemView(
                skuId,
                null,
                null,
                null,
                null,
                Map.of(),
                quantity,
                null,
                null,
                null,
                availableQty,
                false,
                false,
                "SKU_NOT_FOUND"));
        continue;
      }

      boolean purchasable = sku.purchasable();
      boolean inStockForQty = availableQty >= quantity;
      String unavailableReason = null;
      if (!purchasable) {
        unavailableReason = "SKU_INACTIVE";
        hasUnavailable = true;
      } else if (!inStockForQty) {
        unavailableReason = "INSUFFICIENT_STOCK";
        hasUnavailable = true;
      }

      long unitPrice = sku.price().amountMinor();
      long lineTotal = Math.multiplyExact(unitPrice, quantity);
      String currency = sku.price().currency();
      if (cartCurrency == null) {
        cartCurrency = currency;
      }

      totalCount += quantity;
      if (purchasable && cartCurrency.equals(currency)) {
        subtotalMinor = Math.addExact(subtotalMinor, lineTotal);
      }

      views.add(
          new CartItemView(
              sku.skuId(),
              sku.productId(),
              sku.productSlug(),
              sku.productName(),
              sku.skuCode(),
              sku.attributes(),
              quantity,
              unitPrice,
              lineTotal,
              currency,
              availableQty,
              purchasable,
              inStockForQty,
              unavailableReason));
    }

    return new CartView(views, totalCount, subtotalMinor, cartCurrency, hasUnavailable);
  }

  public CartView setItemQuantity(CartOwner owner, UUID skuId, int quantity) {
    if (quantity < 0) {
      throw new IllegalArgumentException("quantity must not be negative");
    }
    if (quantity == 0) {
      cartRepository.removeItem(owner, skuId);
      return getCartView(owner);
    }
    if (quantity > MAX_LINE_QUANTITY) {
      throw new CartLimitExceededException(
          "Quantity per SKU cannot exceed %d".formatted(MAX_LINE_QUANTITY));
    }

    SkuSnapshot sku =
        catalogQueryPort
            .findSkuById(skuId)
            .orElseThrow(() -> new ResourceNotFoundException("Sku", skuId));
    if (!sku.purchasable()) {
      throw new BusinessRuleException("SKU_NOT_PURCHASABLE", "Selected SKU is currently unavailable");
    }

    Map<UUID, Integer> currentItems = cartRepository.findItems(owner);
    if (!currentItems.containsKey(skuId) && currentItems.size() >= MAX_DISTINCT_ITEMS) {
      throw new CartLimitExceededException(
          "Cart cannot hold more than %d distinct items".formatted(MAX_DISTINCT_ITEMS));
    }

    cartRepository.putItem(owner, skuId, quantity);
    return getCartView(owner);
  }

  public CartView removeItem(CartOwner owner, UUID skuId) {
    cartRepository.removeItem(owner, skuId);
    return getCartView(owner);
  }

  public void clearCart(CartOwner owner) {
    cartRepository.clear(owner);
  }

  public CartView mergeGuestCartIntoUser(UUID userId, String guestToken) {
    CartOwner userOwner = CartOwner.user(userId);
    CartOwner guestOwner = CartOwner.guest(guestToken);

    Map<UUID, Integer> guestItems = cartRepository.findItems(guestOwner);
    if (guestItems.isEmpty()) {
      return getCartView(userOwner);
    }

    Map<UUID, Integer> merged = new LinkedHashMap<>(cartRepository.findItems(userOwner));
    for (Map.Entry<UUID, Integer> entry : guestItems.entrySet()) {
      UUID skuId = entry.getKey();
      int guestQty = entry.getValue();
      if (!merged.containsKey(skuId) && merged.size() >= MAX_DISTINCT_ITEMS) {
        continue;
      }
      int combined = Math.min(MAX_LINE_QUANTITY, merged.getOrDefault(skuId, 0) + guestQty);
      merged.put(skuId, combined);
    }

    cartRepository.putAllItems(userOwner, merged);
    cartRepository.clear(guestOwner);
    return getCartView(userOwner);
  }
}
