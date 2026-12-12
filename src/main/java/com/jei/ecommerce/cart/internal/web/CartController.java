package com.jei.ecommerce.cart.internal.web;

import com.jei.ecommerce.cart.internal.models.CartOwner;
import com.jei.ecommerce.cart.internal.models.CartView;
import com.jei.ecommerce.cart.internal.services.CartService;
import com.jei.ecommerce.shared.config.OpenApiConfig;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
@Tag(name = "Cart", description = "Redis-backed shopping cart for guests and authenticated users")
public class CartController {

  public static final String CART_TOKEN_HEADER = "X-Cart-Token";

  private final CartService cartService;

  @GetMapping
  @Operation(
      summary = "Get current shopping cart with live prices and stock flags",
      description =
          "Uses the authenticated user's cart when a Bearer token is provided, or the anonymous"
              + " guest cart identified by X-Cart-Token.")
  public CartView getCart(
      @AuthenticationPrincipal AuthPrincipal principal,
      @Parameter(description = "Anonymous guest cart token (required when unauthenticated)")
          @RequestHeader(name = CART_TOKEN_HEADER, required = false)
          String cartToken) {
    return cartService.getCartView(resolveOwner(principal, cartToken));
  }

  @PutMapping("/items/{skuId}")
  @Operation(
      summary = "Add or update a SKU quantity in the shopping cart",
      description = "Setting quantity to 0 removes the item from the cart.")
  public CartView setItemQuantity(
      @AuthenticationPrincipal AuthPrincipal principal,
      @RequestHeader(name = CART_TOKEN_HEADER, required = false) String cartToken,
      @PathVariable UUID skuId,
      @Valid @RequestBody SetCartItemRequest request) {
    return cartService.setItemQuantity(
        resolveOwner(principal, cartToken), skuId, request.quantity());
  }

  @DeleteMapping("/items/{skuId}")
  @Operation(summary = "Remove a single SKU from the shopping cart")
  public CartView removeItem(
      @AuthenticationPrincipal AuthPrincipal principal,
      @RequestHeader(name = CART_TOKEN_HEADER, required = false) String cartToken,
      @PathVariable UUID skuId) {
    return cartService.removeItem(resolveOwner(principal, cartToken), skuId);
  }

  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Clear all items from the shopping cart")
  public void clearCart(
      @AuthenticationPrincipal AuthPrincipal principal,
      @RequestHeader(name = CART_TOKEN_HEADER, required = false) String cartToken) {
    cartService.clearCart(resolveOwner(principal, cartToken));
  }

  @PostMapping("/merge")
  @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
  @Operation(
      summary = "Merge a guest cart into the authenticated user's cart",
      description =
          "Combines quantities (capped at max per-SKU limit) and deletes the guest cart key.")
  public CartView mergeGuestCart(
      @AuthenticationPrincipal AuthPrincipal principal,
      @Valid @RequestBody MergeCartRequest request) {
    return cartService.mergeGuestCartIntoUser(principal.userId(), request.guestToken());
  }

  private static CartOwner resolveOwner(AuthPrincipal principal, String cartToken) {
    if (principal != null) {
      return CartOwner.user(principal.userId());
    }
    if (cartToken == null || cartToken.isBlank()) {
      throw new IllegalArgumentException(
          "Provide either a Bearer access token or an X-Cart-Token header");
    }
    return CartOwner.guest(cartToken);
  }
}
