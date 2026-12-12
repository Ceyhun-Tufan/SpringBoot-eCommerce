package com.jei.ecommerce.payment.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.DomainException;
import org.springframework.http.HttpStatus;

public class InvalidWebhookSignatureException extends DomainException {

  public InvalidWebhookSignatureException(String message) {
    super("INVALID_WEBHOOK_SIGNATURE", HttpStatus.UNAUTHORIZED, message);
  }
}
