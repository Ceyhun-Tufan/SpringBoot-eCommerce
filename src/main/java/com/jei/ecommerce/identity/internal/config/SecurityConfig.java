package com.jei.ecommerce.identity.internal.config;

import com.jei.ecommerce.identity.internal.repositories.RedisTokenRepository;
import com.jei.ecommerce.identity.internal.services.AuthRateLimiter;
import com.jei.ecommerce.identity.internal.services.JwtTokenService;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties({JwtProperties.class, RateLimitProperties.class})
public class SecurityConfig {

  @Bean
  public PasswordEncoder passwordEncoder() {
    return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
  }

  @Bean
  public JwtEncoder jwtEncoder(JwtProperties jwtProperties) {
    SecretKey key = hmacSecretKey(jwtProperties);
    return new NimbusJwtEncoder(new ImmutableSecret<>(key));
  }

  @Bean
  public JwtDecoder jwtDecoder(JwtProperties jwtProperties) {
    SecretKey key = hmacSecretKey(jwtProperties);
    return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
  }

  @Bean
  public SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      JwtTokenService jwtTokenService,
      RedisTokenRepository redisTokenRepository,
      AuthRateLimiter authRateLimiter,
      RateLimitProperties rateLimitProperties,
      ObjectMapper objectMapper)
      throws Exception {
    var rateLimitFilter =
        new AuthRateLimitFilter(
            authRateLimiter, objectMapper, rateLimitProperties.trustForwardedFor());
    var jwtAuthFilter = new JwtAuthenticationFilter(jwtTokenService, redisTokenRepository);

    return http.csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .exceptionHandling(
            exceptions ->
                exceptions
                    .authenticationEntryPoint(
                        (request, response, ex) ->
                            writeProblem(
                                request,
                                response,
                                objectMapper,
                                HttpStatus.UNAUTHORIZED,
                                "UNAUTHORIZED",
                                "Authentication is required to access this resource"))
                    .accessDeniedHandler(
                        (request, response, ex) ->
                            writeProblem(
                                request,
                                response,
                                objectMapper,
                                HttpStatus.FORBIDDEN,
                                "ACCESS_DENIED",
                                "You do not have permission to perform this action")))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(
                        "/actuator/health/**",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/api/v1/auth/**",
                        "/api/v1/webhooks/**")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/actuator/prometheus")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/products/**", "/api/v1/categories/**")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/cart/merge")
                    .authenticated()
                    .requestMatchers("/api/v1/cart", "/api/v1/cart/items/**")
                    .permitAll()
                    .requestMatchers("/api/v1/admin/**")
                    .hasRole("ADMIN")
                    .anyRequest()
                    .authenticated())
        .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
        .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
        .build();
  }

  private static SecretKey hmacSecretKey(JwtProperties jwtProperties) {
    byte[] secretBytes = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
    return new SecretKeySpec(secretBytes, "HmacSHA256");
  }

  private static void writeProblem(
      HttpServletRequest request,
      HttpServletResponse response,
      ObjectMapper objectMapper,
      HttpStatus status,
      String errorCode,
      String detail)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(status.getReasonPhrase());
    problem.setType(URI.create("urn:ecommerce:error:" + errorCode.toLowerCase(Locale.ROOT)));
    problem.setInstance(URI.create(request.getRequestURI()));
    problem.setProperty("errorCode", errorCode);
    problem.setProperty("timestamp", Instant.now());

    objectMapper.writeValue(response.getOutputStream(), problem);
  }
}
