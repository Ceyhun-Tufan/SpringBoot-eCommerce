package com.jei.ecommerce.shared.idempotency;

/** Result of an idempotent operation, indicating whether it was freshly executed or replayed. */
public record IdempotencyResult<T>(int status, T body, boolean replayed) {}
