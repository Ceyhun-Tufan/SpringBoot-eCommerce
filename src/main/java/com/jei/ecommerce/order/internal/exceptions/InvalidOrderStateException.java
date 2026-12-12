package com.jei.ecommerce.order.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.ConflictException;

public class InvalidOrderStateException extends ConflictException {

  public InvalidOrderStateException(String message) {
    super("INVALID_ORDER_STATE", message);
  }
}
