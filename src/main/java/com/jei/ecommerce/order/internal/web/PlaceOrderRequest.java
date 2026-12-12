package com.jei.ecommerce.order.internal.web;

import com.jei.ecommerce.order.internal.models.ShippingAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record PlaceOrderRequest(
    @NotNull(message = "shippingAddress is required") @Valid ShippingAddress shippingAddress) {}
