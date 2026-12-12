package com.jei.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jei.ecommerce.support.BaseIntegrationTest;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class IdentityIT extends BaseIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;

  @Test
  void fullAuthLifecycleIncludingRotationReuseDetectionAndLogout() throws Exception {
    String email = "alice.integration@example.com";

    // 1. Register -> 201 Created
    MvcResult registerResult =
        mockMvc
            .perform(
                post("/api/v1/auth/register")
                    .header("X-Forwarded-For", "10.0.0.1")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "email": "%s",
                          "password": "StrongPassword123!",
                          "fullName": "Alice Integration"
                        }
                        """
                            .formatted(email)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.user.email").value(email))
            .andExpect(jsonPath("$.user.role").value("CUSTOMER"))
            .andReturn();

    JsonNode registered = objectMapper.readTree(registerResult.getResponse().getContentAsString());
    String accessToken = registered.get("accessToken").asString();
    String firstRefreshToken = registered.get("refreshToken").asString();

    // 2. Duplicate registration -> 409 Conflict (RFC 9457)
    mockMvc
        .perform(
            post("/api/v1/auth/register")
                .header("X-Forwarded-For", "10.0.0.1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "email": "%s",
                      "password": "StrongPassword123!",
                      "fullName": "Alice Duplicate"
                    }
                    """
                        .formatted(email.toUpperCase(Locale.ROOT))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_EXISTS"));

    // 3. Unauthenticated profile access -> 401 Unauthorized
    mockMvc
        .perform(get("/api/v1/users/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

    // 4. Authenticated profile read & update
    mockMvc
        .perform(
            get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fullName").value("Alice Integration"));

    mockMvc
        .perform(
            patch("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"fullName": "Alice Updated"}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fullName").value("Alice Updated"));

    // 5. Refresh token rotation -> issues new refresh token
    MvcResult refreshResult =
        mockMvc
            .perform(
                post("/api/v1/auth/refresh")
                    .header("X-Forwarded-For", "10.0.0.2")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"refreshToken": "%s"}
                        """
                            .formatted(firstRefreshToken)))
            .andExpect(status().isOk())
            .andReturn();

    JsonNode refreshed = objectMapper.readTree(refreshResult.getResponse().getContentAsString());
    String secondRefreshToken = refreshed.get("refreshToken").asString();
    String secondAccessToken = refreshed.get("accessToken").asString();
    assertThat(secondRefreshToken).isNotEqualTo(firstRefreshToken);

    // 6. Replaying old (already rotated) refresh token triggers reuse detection & revokes family
    mockMvc
        .perform(
            post("/api/v1/auth/refresh")
                .header("X-Forwarded-For", "10.0.0.2")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"refreshToken": "%s"}
                    """
                        .formatted(firstRefreshToken)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.errorCode").value("TOKEN_REUSE_DETECTED"));

    // Even the newer token in the compromised family is now revoked
    mockMvc
        .perform(
            post("/api/v1/auth/refresh")
                .header("X-Forwarded-For", "10.0.0.2")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"refreshToken": "%s"}
                    """
                        .formatted(secondRefreshToken)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.errorCode").value("INVALID_TOKEN"));

    // 7. Logout revokes active access token immediately
    mockMvc
        .perform(
            post("/api/v1/auth/logout")
                .header("X-Forwarded-For", "10.0.0.2")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secondAccessToken))
        .andExpect(status().isNoContent());

    mockMvc
        .perform(
            get("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secondAccessToken))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void authEndpointsEnforceRedisRateLimit() throws Exception {
    String rateLimitedIp = "198.51.100.77";
    for (int i = 0; i < 20; i++) {
      mockMvc
          .perform(
              post("/api/v1/auth/login")
                  .header("X-Forwarded-For", rateLimitedIp)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      """
                      {"email": "nobody@example.com", "password": "WrongPassword123!"}
                      """))
          .andExpect(status().isUnauthorized());
    }

    mockMvc
        .perform(
            post("/api/v1/auth/login")
                .header("X-Forwarded-For", rateLimitedIp)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"email": "nobody@example.com", "password": "WrongPassword123!"}
                    """))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"));
  }
}
