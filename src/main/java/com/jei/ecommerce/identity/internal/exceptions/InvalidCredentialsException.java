package com.jei.ecommerce.identity.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.DomainException;
import org.springframework.http.HttpStatus;

public class InvalidCredentialsException extends DomainException {

  public InvalidCredentialsException() {
    super("INVALID_CREDENTIALS", HttpStatus.UNAUTHORIZED, "Invalid email or password");
  }
}
