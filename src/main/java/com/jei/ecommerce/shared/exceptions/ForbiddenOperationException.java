package com.jei.ecommerce.shared.exceptions;

import org.springframework.http.HttpStatus;

public class ForbiddenOperationException extends DomainException {

  public ForbiddenOperationException(String message) {
    super("FORBIDDEN_OPERATION", HttpStatus.FORBIDDEN, message);
  }
}
