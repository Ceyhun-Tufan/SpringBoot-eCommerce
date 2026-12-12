package com.jei.ecommerce.shared.web;

import com.jei.ecommerce.shared.exceptions.DomainException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final String ERROR_URN_PREFIX = "urn:ecommerce:error:";

  @ExceptionHandler(DomainException.class)
  public ProblemDetail handleDomainException(DomainException ex, HttpServletRequest request) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
    problem.setTitle(ex.getStatus().getReasonPhrase());
    problem.setType(URI.create(ERROR_URN_PREFIX + ex.getErrorCode().toLowerCase(Locale.ROOT)));
    problem.setInstance(URI.create(request.getRequestURI()));
    problem.setProperty("errorCode", ex.getErrorCode());
    problem.setProperty("timestamp", Instant.now());
    return problem;
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ProblemDetail handleValidationException(
      MethodArgumentNotValidException ex, HttpServletRequest request) {
    Map<String, String> fieldErrors = new LinkedHashMap<>();
    for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
      fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
    }

    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
    problem.setTitle("Validation Failed");
    problem.setType(URI.create(ERROR_URN_PREFIX + "validation_failed"));
    problem.setInstance(URI.create(request.getRequestURI()));
    problem.setProperty("errorCode", "VALIDATION_FAILED");
    problem.setProperty("errors", fieldErrors);
    problem.setProperty("timestamp", Instant.now());
    return problem;
  }

  @ExceptionHandler(ConstraintViolationException.class)
  public ProblemDetail handleConstraintViolation(
      ConstraintViolationException ex, HttpServletRequest request) {
    Map<String, String> violations = new LinkedHashMap<>();
    ex.getConstraintViolations()
        .forEach(
            violation ->
                violations.putIfAbsent(
                    violation.getPropertyPath().toString(), violation.getMessage()));

    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Constraint validation failed");
    problem.setTitle("Validation Failed");
    problem.setType(URI.create(ERROR_URN_PREFIX + "validation_failed"));
    problem.setInstance(URI.create(request.getRequestURI()));
    problem.setProperty("errorCode", "VALIDATION_FAILED");
    problem.setProperty("errors", violations);
    problem.setProperty("timestamp", Instant.now());
    return problem;
  }

  @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
  public ProblemDetail handleBadRequest(Exception ex, HttpServletRequest request) {
    String detail =
        ex instanceof HttpMessageNotReadableException
            ? "Malformed or unreadable JSON request payload"
            : ex.getMessage();
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    problem.setTitle("Bad Request");
    problem.setType(URI.create(ERROR_URN_PREFIX + "bad_request"));
    problem.setInstance(URI.create(request.getRequestURI()));
    problem.setProperty("errorCode", "BAD_REQUEST");
    problem.setProperty("timestamp", Instant.now());
    return problem;
  }

  @ExceptionHandler(AccessDeniedException.class)
  public ProblemDetail handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.FORBIDDEN, "You do not have permission to perform this action");
    problem.setTitle("Forbidden");
    problem.setType(URI.create(ERROR_URN_PREFIX + "access_denied"));
    problem.setInstance(URI.create(request.getRequestURI()));
    problem.setProperty("errorCode", "ACCESS_DENIED");
    problem.setProperty("timestamp", Instant.now());
    return problem;
  }

  @ExceptionHandler(Exception.class)
  public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
    log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
    problem.setTitle("Internal Server Error");
    problem.setType(URI.create(ERROR_URN_PREFIX + "internal_error"));
    problem.setInstance(URI.create(request.getRequestURI()));
    problem.setProperty("errorCode", "INTERNAL_ERROR");
    problem.setProperty("timestamp", Instant.now());
    return problem;
  }
}
