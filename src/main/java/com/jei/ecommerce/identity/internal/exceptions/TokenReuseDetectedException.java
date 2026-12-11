package com.jei.ecommerce.identity.internal.exceptions;

import com.jei.ecommerce.shared.exceptions.DomainException;
import org.springframework.http.HttpStatus;

public class TokenReuseDetectedException extends DomainException {

  public TokenReuseDetectedException() {
    super(
        "TOKEN_REUSE_DETECTED",
        HttpStatus.UNAUTHORIZED,
        "Refresh token reuse detected; session family has been revoked");
  }
}
