package com.jei.ecommerce.identity.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.DomainException;
import org.springframework.http.HttpStatus;

public class RateLimitExceededException extends DomainException {

  public RateLimitExceededException() {
    super(
        "RATE_LIMIT_EXCEEDED",
        HttpStatus.TOO_MANY_REQUESTS,
        "Too many authentication requests; please try again later");
  }
}
