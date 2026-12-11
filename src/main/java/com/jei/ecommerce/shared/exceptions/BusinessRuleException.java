package com.jei.ecommerce.shared.exceptions;

import org.springframework.http.HttpStatus;

public class BusinessRuleException extends DomainException {

  public BusinessRuleException(String errorCode, String message) {
    super(errorCode, HttpStatus.UNPROCESSABLE_CONTENT, message);
  }
}
