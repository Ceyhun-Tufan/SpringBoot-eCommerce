package com.jei.ecommerce.payment.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.ConflictException;

public class InvalidPaymentStateException extends ConflictException {

  public InvalidPaymentStateException(String message) {
    super("INVALID_PAYMENT_STATE", message);
  }
}
