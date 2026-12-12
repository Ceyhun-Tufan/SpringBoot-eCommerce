package com.jei.ecommerce.cart.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.BusinessRuleException;

public class CartLimitExceededException extends BusinessRuleException {

  public CartLimitExceededException(String message) {
    super("CART_LIMIT_EXCEEDED", message);
  }
}
