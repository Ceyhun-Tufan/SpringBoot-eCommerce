package com.jei.ecommerce.payment.internal.web;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CreatePaymentIntentRequest(
    @NotNull(message = "orderId is required") UUID orderId) {}
