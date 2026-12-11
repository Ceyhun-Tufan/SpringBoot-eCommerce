package com.jei.ecommerce.shared.exceptions;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends DomainException {

  public ResourceNotFoundException(String resource, Object identifier) {
    super(
        "RESOURCE_NOT_FOUND",
        HttpStatus.NOT_FOUND,
        "%s not found for identifier: %s".formatted(resource, identifier));
  }
}
