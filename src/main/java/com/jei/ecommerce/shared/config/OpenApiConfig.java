package com.jei.ecommerce.shared.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

  public static final String BEARER_SCHEME_NAME = "bearerAuth";

  @Bean
  public OpenAPI ecommerceOpenApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("E-Commerce Platform API")
                .version("v1")
                .description(
                    "Modular monolith e-commerce backend built with Spring Boot 4, PostgreSQL, and Redis"))
        .components(
            new Components()
                .addSecuritySchemes(
                    BEARER_SCHEME_NAME,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")));
  }
}
