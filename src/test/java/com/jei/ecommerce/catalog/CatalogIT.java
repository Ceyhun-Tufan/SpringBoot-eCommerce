package com.jei.ecommerce.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jei.ecommerce.catalog.api.CatalogQueryPort;
import com.jei.ecommerce.catalog.api.SkuSnapshot;
import com.jei.ecommerce.support.BaseIntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

class CatalogIT extends BaseIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private StringRedisTemplate redisTemplate;
  @Autowired private CatalogQueryPort catalogQueryPort;

  @Test
  void adminCrudPostgresFullTextSearchCursorPaginationAndRedisCacheEviction() throws Exception {
    String customerToken = registerAndGetToken("catalog.customer@example.com", "10.1.0.1");
    String adminToken = registerAdminAndGetToken("catalog.admin@example.com", "10.1.0.2");

    // 1. Customer cannot create categories (RBAC 403)
    mockMvc
        .perform(
            post("/api/v1/admin/categories")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name": "Electronics", "slug": "electronics"}
                    """))
        .andExpect(status().isForbidden());

    // 2. Admin creates parent & child category
    MvcResult parentRes =
        mockMvc
            .perform(
                post("/api/v1/admin/categories")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"name": "Electronics", "slug": "electronics"}
                        """))
            .andExpect(status().isCreated())
            .andReturn();
    String electronicsId =
        objectMapper.readTree(parentRes.getResponse().getContentAsString()).get("id").asString();

    MvcResult childRes =
        mockMvc
            .perform(
                post("/api/v1/admin/categories")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"name": "Keyboards", "slug": "keyboards", "parentId": "%s"}
                        """
                            .formatted(electronicsId)))
            .andExpect(status().isCreated())
            .andReturn();
    String keyboardsId =
        objectMapper.readTree(childRes.getResponse().getContentAsString()).get("id").asString();

    // 3. Public category tree returns hierarchy (order-independent across shared IT database)
    MvcResult categoriesRes =
        mockMvc.perform(get("/api/v1/categories")).andExpect(status().isOk()).andReturn();
    JsonNode categories =
        objectMapper.readTree(categoriesRes.getResponse().getContentAsString()).get("categories");
    JsonNode electronicsNode = null;
    for (JsonNode category : categories) {
      if ("electronics".equals(category.get("slug").asString())) {
        electronicsNode = category;
        break;
      }
    }
    assertThat(electronicsNode).isNotNull();
    assertThat(electronicsNode.get("children").get(0).get("slug").asString())
        .isEqualTo("keyboards");

    // 4. Create 3 active products and 1 draft product with SKUs
    String p1Id =
        createProduct(
            adminToken,
            keyboardsId,
            "keychron-q1-pro",
            "Keychron Q1 Pro Mechanical Keyboard",
            "Wireless aluminum mechanical keyboard with hot-swappable tactile switches",
            "ACTIVE");
    UUID sku1Id = createSku(adminToken, p1Id, "KQ1-BLK-US", 19900, "USD");

    String p2Id =
        createProduct(
            adminToken,
            keyboardsId,
            "hhkb-hybrid",
            "HHKB Hybrid Compact Keyboard",
            "Compact capacitive mechanical-feel keyboard for programmers",
            "ACTIVE");
    createSku(adminToken, p2Id, "HHKB-WHT-US", 29900, "USD");

    String p3Id =
        createProduct(
            adminToken,
            keyboardsId,
            "ergo-wrist-rest",
            "Walnut Keyboard Wrist Rest",
            "Solid walnut palm rest designed for mechanical keyboards",
            "ACTIVE");
    createSku(adminToken, p3Id, "WRIST-WALNUT", 3900, "USD");

    createProduct(
        adminToken,
        keyboardsId,
        "secret-draft-kb",
        "Unreleased Mechanical Keyboard",
        "Draft product must never appear in public search",
        "DRAFT");

    // 5. Public FTS + price filter + cursor pagination (limit=1 across pages)
    MvcResult page1Res =
        mockMvc
            .perform(
                get("/api/v1/products")
                    .param("q", "mechanical keyboard")
                    .param("category", "keyboards")
                    .param("minPrice", "3000")
                    .param("maxPrice", "25000")
                    .param("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.hasNext").value(true))
            .andReturn();

    JsonNode page1 = objectMapper.readTree(page1Res.getResponse().getContentAsString());
    String firstSlug = page1.get("items").get(0).get("slug").asString();
    String nextCursor = page1.get("nextCursor").asString();

    MvcResult page2Res =
        mockMvc
            .perform(
                get("/api/v1/products")
                    .param("q", "mechanical keyboard")
                    .param("category", "keyboards")
                    .param("minPrice", "3000")
                    .param("maxPrice", "25000")
                    .param("cursor", nextCursor)
                    .param("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.hasNext").value(false))
            .andReturn();

    String secondSlug =
        objectMapper
            .readTree(page2Res.getResponse().getContentAsString())
            .get("items")
            .get(0)
            .get("slug")
            .asString();
    assertThat(List.of(firstSlug, secondSlug))
        .containsExactlyInAnyOrder("keychron-q1-pro", "ergo-wrist-rest");

    // 6. Product detail populates Redis cache and admin update evicts it
    mockMvc
        .perform(get("/api/v1/products/keychron-q1-pro"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Keychron Q1 Pro Mechanical Keyboard"))
        .andExpect(jsonPath("$.skus[0].skuCode").value("KQ1-BLK-US"));

    assertThat(redisTemplate.hasKey("cache:catalog:product::keychron-q1-pro")).isTrue();

    mockMvc
        .perform(
            patch("/api/v1/admin/products/" + p1Id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name": "Keychron Q1 Pro V2 Mechanical Keyboard"}
                    """))
        .andExpect(status().isOk());

    assertThat(redisTemplate.hasKey("cache:catalog:product::keychron-q1-pro")).isFalse();

    mockMvc
        .perform(get("/api/v1/products/keychron-q1-pro"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Keychron Q1 Pro V2 Mechanical Keyboard"));

    // 7. Public module port returns authoritative SKU snapshot
    Map<UUID, SkuSnapshot> snapshots = catalogQueryPort.findSkusByIds(List.of(sku1Id));
    assertThat(snapshots).containsKey(sku1Id);
    assertThat(snapshots.get(sku1Id).price().amountMinor()).isEqualTo(19900L);
    assertThat(snapshots.get(sku1Id).purchasable()).isTrue();
  }

  private String registerAndGetToken(String email, String ip) throws Exception {
    MvcResult res =
        mockMvc
            .perform(
                post("/api/v1/auth/register")
                    .header("X-Forwarded-For", ip)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"email": "%s", "password": "Password123!", "fullName": "Test User"}
                        """
                            .formatted(email)))
            .andExpect(status().isCreated())
            .andReturn();
    return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asString();
  }

  private String registerAdminAndGetToken(String email, String ip) throws Exception {
    registerAndGetToken(email, ip);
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

  private String createProduct(
      String adminToken,
      String categoryId,
      String slug,
      String name,
      String description,
      String status)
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
                          "description": "%s",
                          "status": "%s"
                        }
                        """
                            .formatted(categoryId, slug, name, description, status)))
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
                          "currency": "%s",
                          "attributes": {"layout": "ANSI"}
                        }
                        """
                            .formatted(skuCode, priceMinor, currency)))
            .andExpect(status().isCreated())
            .andReturn();
    return UUID.fromString(
        objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString());
  }
}
