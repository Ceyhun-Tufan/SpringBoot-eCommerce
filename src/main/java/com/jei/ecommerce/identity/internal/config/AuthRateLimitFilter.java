package com.jei.ecommerce.identity.internal.config;

import com.jei.ecommerce.identity.internal.services.AuthRateLimiter;
import com.jei.ecommerce.identity.internal.services.AuthRateLimiter.RateLimitDecision;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@RequiredArgsConstructor
public class AuthRateLimitFilter extends OncePerRequestFilter {

  private static final String AUTH_PATH_PREFIX = "/api/v1/auth/";
  private static final String CHECKOUT_PATH = "/api/v1/orders";

  private final AuthRateLimiter authRateLimiter;
  private final ObjectMapper objectMapper;
  private final boolean trustForwardedFor;

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !isAuthRequest(request) && !isCheckoutRequest(request);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String clientIp = resolveClientIp(request);
    boolean isCheckout = isCheckoutRequest(request);
    RateLimitDecision decision =
        isCheckout
            ? authRateLimiter.checkCheckoutRequest(clientIp)
            : authRateLimiter.checkAuthRequest(clientIp);
    response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));

    if (!decision.allowed()) {
      response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
      response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
      response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()));

      String detail =
          isCheckout
              ? "Too many checkout requests; please try again shortly"
              : "Too many authentication requests; please try again later";
      ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, detail);
      problem.setTitle("Too Many Requests");
      problem.setType(URI.create("urn:ecommerce:error:rate_limit_exceeded"));
      problem.setInstance(URI.create(request.getRequestURI()));
      problem.setProperty("errorCode", "RATE_LIMIT_EXCEEDED");
      problem.setProperty("timestamp", Instant.now());

      objectMapper.writeValue(response.getOutputStream(), problem);
      return;
    }

    filterChain.doFilter(request, response);
  }

  private static boolean isAuthRequest(HttpServletRequest request) {
    return request.getRequestURI().startsWith(AUTH_PATH_PREFIX);
  }

  private static boolean isCheckoutRequest(HttpServletRequest request) {
    return "POST".equalsIgnoreCase(request.getMethod())
        && CHECKOUT_PATH.equals(request.getRequestURI());
  }

  private String resolveClientIp(HttpServletRequest request) {
    if (trustForwardedFor) {
      String forwarded = request.getHeader("X-Forwarded-For");
      if (forwarded != null && !forwarded.isBlank()) {
        int comma = forwarded.indexOf(',');
        return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
      }
    }
    return request.getRemoteAddr();
  }
}
