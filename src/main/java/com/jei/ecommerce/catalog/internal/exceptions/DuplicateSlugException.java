package com.jei.ecommerce.catalog.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.ConflictException;

public class DuplicateSlugException extends ConflictException {

  public DuplicateSlugException(String resource, String slug) {
    super("DUPLICATE_SLUG", "%s with slug '%s' already exists".formatted(resource, slug));
  }
}
