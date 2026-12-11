package com.jei.ecommerce.shared.exceptions;

import org.springframework.http.HttpStatus;

public class ConflictException extends DomainException {

  public ConflictException(String errorCode, String message) {
    super(errorCode, HttpStatus.CONFLICT, message);
  }
}
