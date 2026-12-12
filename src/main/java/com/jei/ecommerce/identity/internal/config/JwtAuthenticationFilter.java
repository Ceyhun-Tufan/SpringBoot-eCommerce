package com.jei.ecommerce.identity.internal.config;

import com.jei.ecommerce.identity.internal.exceptions.InvalidTokenException;
import com.jei.ecommerce.identity.internal.repositories.RedisTokenRepository;
import com.jei.ecommerce.identity.internal.services.JwtTokenService;
import com.jei.ecommerce.shared.security.AuthPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

  private static final String BEARER_PREFIX = "Bearer ";

  private final JwtTokenService jwtTokenService;
  private final RedisTokenRepository redisTokenRepository;

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
    if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
      filterChain.doFilter(request, response);
      return;
    }

    String rawToken = authHeader.substring(BEARER_PREFIX.length()).trim();
    if (rawToken.isEmpty()) {
      filterChain.doFilter(request, response);
      return;
    }

    try {
      AuthPrincipal principal = jwtTokenService.parseAccessToken(rawToken);
      if (redisTokenRepository.isAccessTokenRevoked(principal.tokenId())) {
        SecurityContextHolder.clearContext();
      } else {
        var authority = new SimpleGrantedAuthority("ROLE_" + principal.role());
        var authentication = new UsernamePasswordAuthenticationToken(principal, null, List.of(authority));
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
      }
    } catch (InvalidTokenException ex) {
      log.debug("Rejected JWT on {}: {}", request.getRequestURI(), ex.getMessage());
      SecurityContextHolder.clearContext();
    } catch (DataAccessException ex) {
      log.error(
          "Redis token revocation lookup unavailable on {}; failing closed for Bearer request: {}",
          request.getRequestURI(),
          ex.getMessage());
      SecurityContextHolder.clearContext();
    }

    filterChain.doFilter(request, response);
  }
}
