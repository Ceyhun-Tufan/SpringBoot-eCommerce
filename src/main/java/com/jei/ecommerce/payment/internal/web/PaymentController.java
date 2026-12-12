package com.jei.ecommerce.payment.internal.web;

import com.jei.ecommerce.payment.internal.models.PaymentView;
import com.jei.ecommerce.payment.internal.services.PaymentService;
import com.jei.ecommerce.shared.config.OpenApiConfig;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
@Tag(name = "Payments", description = "Payment intent initiation and status lookup")
public class PaymentController {

  private final PaymentService paymentService;

  @PostMapping("/intents")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Create or fetch an idempotent payment intent for a PENDING_PAYMENT order",
      description = "Enforces owner or ADMIN authorization on the target order.")
  public PaymentView createPaymentIntent(
      @AuthenticationPrincipal AuthPrincipal principal,
      @Valid @RequestBody CreatePaymentIntentRequest request) {
    return paymentService.createOrGetPaymentIntent(principal, request.orderId());
  }

  @GetMapping("/orders/{orderId}")
  @Operation(summary = "Get payment details for a specific order (owner or ADMIN only)")
  public PaymentView getPaymentForOrder(
      @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID orderId) {
    return paymentService.getPaymentForOrder(principal, orderId);
  }
}
