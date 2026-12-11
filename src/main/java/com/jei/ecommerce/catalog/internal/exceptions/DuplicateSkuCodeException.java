package com.jei.ecommerce.catalog.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.ConflictException;

public class DuplicateSkuCodeException extends ConflictException {

  public DuplicateSkuCodeException(String skuCode) {
    super("DUPLICATE_SKU_CODE", "SKU with code '%s' already exists".formatted(skuCode));
  }
}
