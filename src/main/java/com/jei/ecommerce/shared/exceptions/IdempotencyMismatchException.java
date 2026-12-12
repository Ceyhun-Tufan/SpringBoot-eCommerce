package com.jei.ecommerce.shared.exceptions;

public class IdempotencyMismatchException extends BusinessRuleException {

  public IdempotencyMismatchException(String message) {
    super("IDEMPOTENCY_PAYLOAD_MISMATCH", message);
  }
}
