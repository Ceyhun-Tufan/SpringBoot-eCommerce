package com.jei.ecommerce.cart.api;

import java.util.UUID;

public interface CartPort {

  CartSnapshot getUserCart(UUID userId);

  void clearUserCart(UUID userId);
}
