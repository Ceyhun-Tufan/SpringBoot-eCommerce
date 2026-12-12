package com.jei.ecommerce.order.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.BusinessRuleException;
import java.util.UUID;

public class OrderItemUnavailableException extends BusinessRuleException {

  public OrderItemUnavailableException(UUID skuId, String reason) {
    super(
        "ORDER_ITEM_UNAVAILABLE",
        "SKU %s cannot be purchased: %s".formatted(skuId, reason));
  }
}
