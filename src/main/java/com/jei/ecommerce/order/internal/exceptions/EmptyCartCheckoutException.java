package com.jei.ecommerce.order.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.BusinessRuleException;

public class EmptyCartCheckoutException extends BusinessRuleException {

  public EmptyCartCheckoutException() {
    super("EMPTY_CART", "Cannot place an order with an empty shopping cart");
  }
}
