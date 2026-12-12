package com.jei.ecommerce.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.inventory.api.StockSnapshot;
import com.jei.ecommerce.inventory.internal.services.InventoryService;
import com.jei.ecommerce.order.api.OrderPort;
import com.jei.ecommerce.order.internal.web.OrderController;
import com.jei.ecommerce.support.BaseIntegrationTest;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class OrderIT extends BaseIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private InventoryPort inventoryPort;
  @Autowired private InventoryService inventoryService;
  @Autowired private OrderPort orderPort;

  @Test
  void idempotentCheckoutBolaCursorPaginationCancellationAndExpiry() throws Exception {
    String adminToken = registerAdminAndGetToken("order.admin@example.com", "10.4.0.1");
    String aliceToken = registerAndGetToken("order.alice@example.com", "10.4.0.2");
    String bobToken = registerAndGetToken("order.bob@example.com", "10.4.0.3");

    String categoryId = createCategory(adminToken, "Audio", "order-audio");
    String productId = createProduct(adminToken, categoryId, "order-studio-headphones", "Studio Headphones");
    UUID skuId = createSku(adminToken, productId, "ORD-HDPH-BLK", 24900, "USD");
    restock(adminToken, skuId, 10);

    // 1. Alice adds 2 units to cart and places order with Idempotency-Key
    addToCart(aliceToken, skuId, 2);

    String shippingPayload1 =
        """
        {
          "shippingAddress": {
            "recipientName": "Alice Smith",
            "line1": "100 Main St",
            "city": "Berlin",
            "postalCode": "10115",
            "countryCode": "de"
          }
        }
        """;

    String idempotencyKey1 = "checkout-" + UUID.randomUUID();
    MvcResult order1Res =
        mockMvc
            .perform(
                post("/api/v1/orders")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                    .header(OrderController.IDEMPOTENCY_KEY_HEADER, idempotencyKey1)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(shippingPayload1))
            .andExpect(status().isCreated())
            .andExpect(header().string(OrderController.IDEMPOTENCY_REPLAYED_HEADER, "false"))
            .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$.totalMinor").value(49800))
            .andExpect(jsonPath("$.currency").value("USD"))
            .andExpect(jsonPath("$.shippingAddress.countryCode").value("DE"))
            .andExpect(jsonPath("$.items[0].skuCode").value("ORD-HDPH-BLK"))
            .andReturn();

    UUID order1Id =
        UUID.fromString(
            objectMapper.readTree(order1Res.getResponse().getContentAsString()).get("id").asString());

    // Stock reserved (8 available, 2 reserved) and cart cleared after commit
    StockSnapshot afterOrder1 = inventoryPort.findStock(skuId).orElseThrow();
    assertThat(afterOrder1.availableQty()).isEqualTo(8);
    assertThat(afterOrder1.reservedQty()).isEqualTo(2);

    mockMvc
        .perform(get("/api/v1/cart").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0));

    // 2. Duplicate retry with identical Idempotency-Key + payload replays original 201 without double-reserving
    mockMvc
        .perform(
            post("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                .header(OrderController.IDEMPOTENCY_KEY_HEADER, idempotencyKey1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(shippingPayload1))
        .andExpect(status().isCreated())
        .andExpect(header().string(OrderController.IDEMPOTENCY_REPLAYED_HEADER, "true"))
        .andExpect(jsonPath("$.id").value(order1Id.toString()));

    assertThat(inventoryPort.findStock(skuId).orElseThrow().reservedQty()).isEqualTo(2);

    // 3. Reusing same Idempotency-Key with different payload returns 422 IDEMPOTENCY_PAYLOAD_MISMATCH
    String differentShippingPayload =
        """
        {
          "shippingAddress": {
            "recipientName": "Alice Smith",
            "line1": "999 Other Ave",
            "city": "Munich",
            "postalCode": "80331",
            "countryCode": "DE"
          }
        }
        """;

    mockMvc
        .perform(
            post("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                .header(OrderController.IDEMPOTENCY_KEY_HEADER, idempotencyKey1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(differentShippingPayload))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.errorCode").value("IDEMPOTENCY_PAYLOAD_MISMATCH"));

    // 4. BOLA: Bob cannot read or cancel Alice's order (403); Admin can read it (200)
    mockMvc
        .perform(
            get("/api/v1/orders/" + order1Id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            post("/api/v1/orders/" + order1Id + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            get("/api/v1/orders/" + order1Id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(order1Id.toString()));

    // 5. Alice places a 2nd order -> cursor pagination traverses both newest-first
    addToCart(aliceToken, skuId, 1);
    MvcResult order2Res =
        mockMvc
            .perform(
                post("/api/v1/orders")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                    .header(OrderController.IDEMPOTENCY_KEY_HEADER, "checkout-" + UUID.randomUUID())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(shippingPayload1))
            .andExpect(status().isCreated())
            .andReturn();
    UUID order2Id =
        UUID.fromString(
            objectMapper.readTree(order2Res.getResponse().getContentAsString()).get("id").asString());

    MvcResult page1Res =
        mockMvc
            .perform(
                get("/api/v1/orders")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                    .param("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.hasNext").value(true))
            .andReturn();
    JsonNode page1 = objectMapper.readTree(page1Res.getResponse().getContentAsString());
    String firstId = page1.get("items").get(0).get("id").asString();
    String nextCursor = page1.get("nextCursor").asString();

    MvcResult page2Res =
        mockMvc
            .perform(
                get("/api/v1/orders")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                    .param("cursor", nextCursor)
                    .param("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.hasNext").value(false))
            .andReturn();
    String secondId =
        objectMapper
            .readTree(page2Res.getResponse().getContentAsString())
            .get("items")
            .get(0)
            .get("id")
            .asString();
    assertThat(List.of(firstId, secondId))
        .containsExactly(order2Id.toString(), order1Id.toString());

    // 6. Cancel order1 -> status CANCELLED, reserved stock released (+2 back to available)
    mockMvc
        .perform(
            post("/api/v1/orders/" + order1Id + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason": "Changed shipping plan"}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.cancellationReason").value("Changed shipping plan"));

    StockSnapshot afterCancel = inventoryPort.findStock(skuId).orElseThrow();
    assertThat(afterCancel.availableQty()).isEqualTo(9);
    assertThat(afterCancel.reservedQty()).isEqualTo(1);

    // 7. Invalid state transition: cancelling an already PAID or CANCELLED order returns 409
    orderPort.markOrderPaid(order2Id);
    mockMvc
        .perform(
            post("/api/v1/orders/" + order2Id + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("INVALID_ORDER_STATE"));

    // 8. Reservation expiry listener asynchronously cancels a pending order
    addToCart(aliceToken, skuId, 1);
    MvcResult order3Res =
        mockMvc
            .perform(
                post("/api/v1/orders")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                    .header(OrderController.IDEMPOTENCY_KEY_HEADER, "checkout-" + UUID.randomUUID())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(shippingPayload1))
            .andExpect(status().isCreated())
            .andReturn();
    UUID order3Id =
        UUID.fromString(
            objectMapper.readTree(order3Res.getResponse().getContentAsString()).get("id").asString());

    inventoryService.expireOrderReservation(order3Id);
    waitUntilOrderStatus(order3Id, "CANCELLED", Duration.ofSeconds(10));
  }

  @Test
  void concurrentDoubleClickWithSameIdempotencyKeyCreatesOnlyOneOrder() throws Exception {
    String adminToken = registerAdminAndGetToken("order.conc.admin@example.com", "10.4.1.1");
    String buyerToken = registerAndGetToken("order.conc.buyer@example.com", "10.4.1.2");

    String categoryId = createCategory(adminToken, "Wearables", "order-wearables");
    String productId = createProduct(adminToken, categoryId, "order-smart-ring", "Smart Ring");
    UUID skuId = createSku(adminToken, productId, "ORD-RING-TI", 29900, "USD");
    restock(adminToken, skuId, 5);
    addToCart(buyerToken, skuId, 2);

    String sameKey = "double-click-" + UUID.randomUUID();
    String payload =
        """
        {
          "shippingAddress": {
            "recipientName": "Concurrent Buyer",
            "line1": "42 Concurrency Ln",
            "city": "Zurich",
            "postalCode": "8001",
            "countryCode": "CH"
          }
        }
        """;

    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    Callable<String> submit =
        () -> {
          ready.countDown();
          start.await();
          MvcResult res =
              mockMvc
                  .perform(
                      post("/api/v1/orders")
                          .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyerToken)
                          .header(OrderController.IDEMPOTENCY_KEY_HEADER, sameKey)
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(payload))
                  .andExpect(status().isCreated())
                  .andReturn();
          return objectMapper
              .readTree(res.getResponse().getContentAsString())
              .get("id")
              .asString();
        };

    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      Future<String> f1 = executor.submit(submit);
      Future<String> f2 = executor.submit(submit);
      ready.await();
      start.countDown();
      String id1 = f1.get();
      String id2 = f2.get();
      assertThat(id1).isEqualTo(id2);
    }

    StockSnapshot stock = inventoryPort.findStock(skuId).orElseThrow();
    assertThat(stock.availableQty()).isEqualTo(3);
    assertThat(stock.reservedQty()).isEqualTo(2);
  }

  private void waitUntilOrderStatus(UUID orderId, String expectedStatus, Duration timeout)
      throws InterruptedException {
    long deadline = System.nanoTime() + timeout.toNanos();
    while (System.nanoTime() < deadline) {
      var summary = orderPort.findOrderSummary(orderId);
      if (summary.isPresent() && expectedStatus.equals(summary.get().status())) {
        return;
      }
      Thread.sleep(50);
    }
    assertThat(orderPort.findOrderSummary(orderId))
        .isPresent()
        .get()
        .extracting(s -> s.status())
        .isEqualTo(expectedStatus);
  }

  private void addToCart(String token, UUID skuId, int qty) throws Exception {
    mockMvc
        .perform(
            put("/api/v1/cart/items/" + skuId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"quantity": %d}
                    """.formatted(qty)))
        .andExpect(status().isOk());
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
                        {"email": "%s", "password": "Password123!", "fullName": "Order User"}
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
                          "description": "Order integration test product",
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
