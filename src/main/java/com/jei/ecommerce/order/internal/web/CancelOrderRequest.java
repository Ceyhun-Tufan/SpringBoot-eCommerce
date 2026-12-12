package com.jei.ecommerce.order.internal.web;

import jakarta.validation.constraints.Size;

public record CancelOrderRequest(
    @Size(max = 250, message = "reason must not exceed 250 characters") String reason) {}
