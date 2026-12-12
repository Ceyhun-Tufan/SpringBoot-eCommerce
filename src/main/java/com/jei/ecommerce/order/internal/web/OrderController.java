package com.jei.ecommerce.order.internal.web;

import com.jei.ecommerce.order.internal.models.OrderSummaryView;
import com.jei.ecommerce.order.internal.models.OrderView;
import com.jei.ecommerce.order.internal.services.CheckoutService;
import com.jei.ecommerce.order.internal.services.OrderService;
import com.jei.ecommerce.shared.config.OpenApiConfig;
import com.jei.ecommerce.shared.idempotency.IdempotencyResult;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import com.jei.ecommerce.shared.web.CursorPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
@Tag(name = "Orders", description = "Idempotent checkout and order lifecycle management")
public class OrderController {

  public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
  public static final String IDEMPOTENCY_REPLAYED_HEADER = "Idempotency-Replayed";

  private final CheckoutService checkoutService;
  private final OrderService orderService;

  @PostMapping
  @Operation(
      summary = "Place a new order from the authenticated user's cart",
      description =
          "Requires an Idempotency-Key header. Reserves stock atomically, snapshots authoritative"
              + " catalog prices, emits OrderPlacedEvent via transactional outbox, and clears the"
              + " Redis cart after commit.")
  public ResponseEntity<OrderView> placeOrder(
      @AuthenticationPrincipal AuthPrincipal principal,
      @Parameter(description = "Unique client-generated key preventing duplicate checkouts")
          @RequestHeader(name = IDEMPOTENCY_KEY_HEADER, required = false)
          String idempotencyKey,
      @Valid @RequestBody PlaceOrderRequest request) {
    IdempotencyResult<OrderView> result =
        checkoutService.placeOrder(principal.userId(), idempotencyKey, request.shippingAddress());
    return ResponseEntity.status(result.status())
        .header(IDEMPOTENCY_REPLAYED_HEADER, String.valueOf(result.replayed()))
        .body(result.body());
  }

  @GetMapping
  @Operation(summary = "List the authenticated user's orders using cursor pagination")
  public CursorPage<OrderSummaryView> listOrders(
      @AuthenticationPrincipal AuthPrincipal principal,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer limit) {
    return orderService.listUserOrders(principal, cursor, limit);
  }

  @GetMapping("/{orderId}")
  @Operation(summary = "Get full order details (owner or ADMIN only)")
  public OrderView getOrder(
      @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID orderId) {
    return orderService.getOrder(principal, orderId);
  }

  @PostMapping("/{orderId}/cancel")
  @Operation(
      summary = "Cancel a PENDING_PAYMENT order and release its stock reservation",
      description = "Enforces strict order state machine and owner/ADMIN authorization.")
  public OrderView cancelOrder(
      @AuthenticationPrincipal AuthPrincipal principal,
      @PathVariable UUID orderId,
      @Valid @RequestBody(required = false) CancelOrderRequest request) {
    String reason = request == null ? null : request.reason();
    return orderService.cancelOrder(principal, orderId, reason);
  }
}
