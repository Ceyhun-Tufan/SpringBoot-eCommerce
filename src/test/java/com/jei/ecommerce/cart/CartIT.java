package com.jei.ecommerce.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jei.ecommerce.cart.api.CartPort;
import com.jei.ecommerce.cart.api.CartSnapshot;
import com.jei.ecommerce.cart.internal.repositories.RedisCartRepository;
import com.jei.ecommerce.cart.internal.web.CartController;
import com.jei.ecommerce.support.BaseIntegrationTest;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class CartIT extends BaseIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private StringRedisTemplate redisTemplate;
  @Autowired private CartPort cartPort;

  @Test
  void guestCartTtlLiveHydrationMergeAndInactiveSkuFlagging() throws Exception {
    String adminToken = registerAdminAndGetToken("cart.admin@example.com", "10.3.0.1");
    AuthUser customer = registerAndGetUser("cart.customer@example.com", "10.3.0.2");

    String categoryId = createCategory(adminToken, "Peripherals", "cart-peripherals");
    String product1Id =
        createProduct(adminToken, categoryId, "cart-pro-mouse", "Pro Wireless Mouse");
    UUID sku1Id = createSku(adminToken, product1Id, "CART-MOUSE-BLK", 7900, "USD");
    restock(adminToken, sku1Id, 5);

    String product2Id =
        createProduct(adminToken, categoryId, "cart-desk-mat", "Wool Desk Mat");
    UUID sku2Id = createSku(adminToken, product2Id, "CART-MAT-GRY", 3500, "USD");
    restock(adminToken, sku2Id, 10);

    // 1. Missing both Bearer token and X-Cart-Token returns 400
    mockMvc
        .perform(get("/api/v1/cart"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));

    // 2. Unauthenticated guest cannot call /merge (401)
    String guestToken = "guest_cart_token_abcdef123456";
    mockMvc
        .perform(
            post("/api/v1/cart/merge")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"guestToken": "%s"}
                    """.formatted(guestToken)))
        .andExpect(status().isUnauthorized());

    // 3. Guest adds SKU1 (qty 2) and SKU2 (qty 1) and checks live hydration + 7-day TTL
    mockMvc
        .perform(
            put("/api/v1/cart/items/" + sku1Id)
                .header(CartController.CART_TOKEN_HEADER, guestToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"quantity": 2}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalItemCount").value(2))
        .andExpect(jsonPath("$.subtotalMinor").value(15800))
        .andExpect(jsonPath("$.currency").value("USD"))
        .andExpect(jsonPath("$.hasUnavailableItems").value(false))
        .andExpect(jsonPath("$.items[0].availableQty").value(5))
        .andExpect(jsonPath("$.items[0].inStockForQuantity").value(true));

    mockMvc
        .perform(
            put("/api/v1/cart/items/" + sku2Id)
                .header(CartController.CART_TOKEN_HEADER, guestToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"quantity": 1}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalItemCount").value(3))
        .andExpect(jsonPath("$.subtotalMinor").value(19300));

    String guestKey = "cart:guest:" + guestToken;
    Long guestTtlSeconds = redisTemplate.getExpire(guestKey, TimeUnit.SECONDS);
    assertThat(guestTtlSeconds)
        .isNotNull()
        .isGreaterThan(RedisCartRepository.GUEST_CART_TTL.toSeconds() - 120)
        .isLessThanOrEqualTo(RedisCartRepository.GUEST_CART_TTL.toSeconds());

    // 4. Exceeding available stock flags INSUFFICIENT_STOCK cleanly
    mockMvc
        .perform(
            put("/api/v1/cart/items/" + sku1Id)
                .header(CartController.CART_TOKEN_HEADER, guestToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"quantity": 8}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hasUnavailableItems").value(true));

    // Reset guest SKU1 back to qty 2 before merge
    mockMvc
        .perform(
            put("/api/v1/cart/items/" + sku1Id)
                .header(CartController.CART_TOKEN_HEADER, guestToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"quantity": 2}
                    """))
        .andExpect(status().isOk());

    // 5. Authenticated customer adds SKU1 (qty 1) -> 30-day TTL
    mockMvc
        .perform(
            put("/api/v1/cart/items/" + sku1Id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"quantity": 1}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalItemCount").value(1));

    String userKey = "cart:user:" + customer.userId();
    Long userTtlSeconds = redisTemplate.getExpire(userKey, TimeUnit.SECONDS);
    assertThat(userTtlSeconds)
        .isNotNull()
        .isGreaterThan(RedisCartRepository.USER_CART_TTL.toSeconds() - 120)
        .isLessThanOrEqualTo(RedisCartRepository.USER_CART_TTL.toSeconds());

    // 6. Customer merges guest cart -> SKU1=3, SKU2=1, guest key deleted
    mockMvc
        .perform(
            post("/api/v1/cart/merge")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"guestToken": "%s"}
                    """.formatted(guestToken)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalItemCount").value(4))
        .andExpect(jsonPath("$.subtotalMinor").value(3 * 7900 + 3500))
        .andExpect(jsonPath("$.hasUnavailableItems").value(false));

    assertThat(redisTemplate.hasKey(guestKey)).isFalse();

    CartSnapshot portSnapshot = cartPort.getUserCart(customer.userId());
    assertThat(portSnapshot.items()).hasSize(2);

    // 7. Admin archives product2 -> cart read stays 200, flags SKU_INACTIVE, excludes from subtotal
    mockMvc
        .perform(
            patch("/api/v1/admin/products/" + product2Id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"status": "ARCHIVED"}
                    """))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            get("/api/v1/cart").header(HttpHeaders.AUTHORIZATION, "Bearer " + customer.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hasUnavailableItems").value(true))
        .andExpect(jsonPath("$.subtotalMinor").value(3 * 7900));

    // 8. Removing single item & clearing cart work cleanly
    mockMvc
        .perform(
            delete("/api/v1/cart/items/" + sku2Id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hasUnavailableItems").value(false))
        .andExpect(jsonPath("$.items.length()").value(1));

    mockMvc
        .perform(
            delete("/api/v1/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer.token()))
        .andExpect(status().isNoContent());

    mockMvc
        .perform(
            get("/api/v1/cart").header(HttpHeaders.AUTHORIZATION, "Bearer " + customer.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0))
        .andExpect(jsonPath("$.subtotalMinor").value(0));
  }

  private record AuthUser(UUID userId, String token) {}

  private AuthUser registerAndGetUser(String email, String ip) throws Exception {
    MvcResult res =
        mockMvc
            .perform(
                post("/api/v1/auth/register")
                    .header("X-Forwarded-For", ip)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"email": "%s", "password": "Password123!", "fullName": "Cart User"}
                        """
                            .formatted(email)))
            .andExpect(status().isCreated())
            .andReturn();
    JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString());
    return new AuthUser(
        UUID.fromString(root.get("user").get("id").asString()),
        root.get("accessToken").asString());
  }

  private String registerAdminAndGetToken(String email, String ip) throws Exception {
    registerAndGetUser(email, ip);
    jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE email = ?", email);
    MvcResult res =
        mockMvc
            .perform(
                post("/api/v1/auth/login")
                    .header("X-Forwarded-For", ip)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"email": "%s", "password": "Password123!"}
                        """
                            .formatted(email)))
            .andExpect(status().isOk())
            .andReturn();
    return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asString();
  }

  private String createCategory(String adminToken, String name, String slug) throws Exception {
    MvcResult res =
        mockMvc
            .perform(
                post("/api/v1/admin/categories")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"name": "%s", "slug": "%s"}
                        """.formatted(name, slug)))
            .andExpect(status().isCreated())
            .andReturn();
    return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString();
  }

  private String createProduct(String adminToken, String categoryId, String slug, String name)
      throws Exception {
    MvcResult res =
        mockMvc
            .perform(
                post("/api/v1/admin/products")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "categoryId": "%s",
                          "slug": "%s",
                          "name": "%s",
                          "description": "Cart integration test product",
                          "status": "ACTIVE"
                        }
                        """
                            .formatted(categoryId, slug, name)))
            .andExpect(status().isCreated())
            .andReturn();
    return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString();
  }

  private UUID createSku(
      String adminToken, String productId, String skuCode, long priceMinor, String currency)
      throws Exception {
    MvcResult res =
        mockMvc
            .perform(
                post("/api/v1/admin/products/" + productId + "/skus")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "skuCode": "%s",
                          "priceMinor": %d,
                          "currency": "%s"
                        }
                        """
                            .formatted(skuCode, priceMinor, currency)))
            .andExpect(status().isCreated())
            .andReturn();
    return UUID.fromString(
        objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString());
  }

  private void restock(String adminToken, UUID skuId, int quantity) throws Exception {
    mockMvc
        .perform(
            patch("/api/v1/admin/inventory/" + skuId + "/restock")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"quantity": %d}
                    """.formatted(quantity)))
        .andExpect(status().isOk());
  }
}
