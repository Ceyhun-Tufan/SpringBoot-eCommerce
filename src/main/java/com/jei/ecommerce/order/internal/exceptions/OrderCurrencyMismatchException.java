package com.jei.ecommerce.order.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.BusinessRuleException;

public class OrderCurrencyMismatchException extends BusinessRuleException {

  public OrderCurrencyMismatchException(String expectedCurrency, String actualCurrency) {
    super(
        "MIXED_CART_CURRENCIES",
        "All items in a single order must share one currency (found %s and %s)"
            .formatted(expectedCurrency, actualCurrency));
  }
}
