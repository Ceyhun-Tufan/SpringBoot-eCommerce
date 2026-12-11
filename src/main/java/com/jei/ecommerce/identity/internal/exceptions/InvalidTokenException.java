package com.jei.ecommerce.identity.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.DomainException;
import org.springframework.http.HttpStatus;

public class InvalidTokenException extends DomainException {

  public InvalidTokenException(String message) {
    super("INVALID_TOKEN", HttpStatus.UNAUTHORIZED, message);
  }
}
