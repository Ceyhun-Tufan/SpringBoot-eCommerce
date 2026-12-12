package com.jei.ecommerce.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jei.ecommerce.inventory.api.InventoryPort;
import com.jei.ecommerce.inventory.api.StockSnapshot;
import com.jei.ecommerce.notification.api.NotificationQueryPort;
import com.jei.ecommerce.notification.api.NotificationRecord;
import com.jei.ecommerce.order.api.OrderPort;
import com.jei.ecommerce.order.internal.web.OrderController;
import com.jei.ecommerce.payment.internal.config.PaymentProperties;
import com.jei.ecommerce.payment.internal.utils.WebhookSignatureVerifier;
import com.jei.ecommerce.payment.internal.web.PaymentWebhookController;
import com.jei.ecommerce.support.BaseIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class PaymentAndNotificationIT extends BaseIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private InventoryPort inventoryPort;
  @Autowired private OrderPort orderPort;
  @Autowired private NotificationQueryPort notificationQueryPort;
  @Autowired private PaymentProperties paymentProperties;

  @Test
  void endToEndGoldenPathSagaCommitsInventoryMarksOrderPaidAndNotifiesBuyer() throws Exception {
    String adminToken = registerAdminAndGetToken("pay.admin@example.com", "10.5.0.1");
    AuthUser alice = registerAndGetUser("pay.alice@example.com", "10.5.0.2");
    AuthUser bob = registerAndGetUser("pay.bob@example.com", "10.5.0.3");

    String categoryId = createCategory(adminToken, "Monitors", "pay-monitors");
    String productId = createProduct(adminToken, categoryId, "pay-oled-4k", "OLED 4K Monitor");
    UUID skuId = createSku(adminToken, productId, "PAY-OLED-32", 89900, "USD");
    restock(adminToken, skuId, 10);

    // 1. Alice adds 2 monitors to cart and places order
    addToCart(alice.token(), skuId, 2);
    UUID orderId = placeOrder(alice.token());

    // Stock reserved: 8 available, 2 reserved
    StockSnapshot afterCheckout = inventoryPort.findStock(skuId).orElseThrow();
    assertThat(afterCheckout.availableQty()).isEqualTo(8);
    assertThat(afterCheckout.reservedQty()).isEqualTo(2);

    // 2. BOLA check: Bob cannot initiate payment for Alice's order (403)
    mockMvc
        .perform(
            post("/api/v1/payments/intents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bob.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"orderId": "%s"}
                    """.formatted(orderId)))
        .andExpect(status().isForbidden());

    // 3. Alice initiates payment intent (idempotent on repeat call)
    MvcResult intentRes1 =
        mockMvc
            .perform(
                post("/api/v1/payments/intents")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"orderId": "%s"}
                        """.formatted(orderId)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("INITIATED"))
            .andExpect(jsonPath("$.amountMinor").value(179800))
            .andReturn();
    JsonNode intent1 = objectMapper.readTree(intentRes1.getResponse().getContentAsString());
    String providerPaymentId = intent1.get("providerPaymentId").asString();

    MvcResult intentRes2 =
        mockMvc
            .perform(
                post("/api/v1/payments/intents")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"orderId": "%s"}
                        """.formatted(orderId)))
            .andExpect(status().isCreated())
            .andReturn();
    assertThat(
            objectMapper
                .readTree(intentRes2.getResponse().getContentAsString())
                .get("providerPaymentId")
                .asString())
        .isEqualTo(providerPaymentId);

    // 4. Reject tampered HMAC signature and stale timestamp (401)
    String webhookBody =
        """
        {"eventId":"evt_pay_ok_%s","providerPaymentId":"%s","eventType":"PAYMENT_SUCCEEDED"}
        """
            .formatted(orderId, providerPaymentId)
            .trim();
    long nowTs = Instant.now().getEpochSecond();
    String validSig =
        WebhookSignatureVerifier.sign(paymentProperties.webhookSecret(), nowTs, webhookBody);

    mockMvc
        .perform(
            post("/api/v1/webhooks/payments")
                .header(PaymentWebhookController.TIMESTAMP_HEADER, String.valueOf(nowTs))
                .header(PaymentWebhookController.SIGNATURE_HEADER, "deadbeef0000")
                .contentType(MediaType.APPLICATION_JSON)
                .content(webhookBody))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.errorCode").value("INVALID_WEBHOOK_SIGNATURE"));

    long staleTs = Instant.now().minusSeconds(600).getEpochSecond();
    String staleSig =
        WebhookSignatureVerifier.sign(paymentProperties.webhookSecret(), staleTs, webhookBody);
    mockMvc
        .perform(
            post("/api/v1/webhooks/payments")
                .header(PaymentWebhookController.TIMESTAMP_HEADER, String.valueOf(staleTs))
                .header(PaymentWebhookController.SIGNATURE_HEADER, staleSig)
                .contentType(MediaType.APPLICATION_JSON)
                .content(webhookBody))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.errorCode").value("INVALID_WEBHOOK_SIGNATURE"));

    // 5. Deliver valid signed PAYMENT_SUCCEEDED webhook
    mockMvc
        .perform(
            post("/api/v1/webhooks/payments")
                .header(PaymentWebhookController.TIMESTAMP_HEADER, String.valueOf(nowTs))
                .header(PaymentWebhookController.SIGNATURE_HEADER, validSig)
                .contentType(MediaType.APPLICATION_JSON)
                .content(webhookBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outcome").value("PROCESSED"))
        .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"));

    // 6. Replaying identical webhook event is cleanly deduplicated
    mockMvc
        .perform(
            post("/api/v1/webhooks/payments")
                .header(PaymentWebhookController.TIMESTAMP_HEADER, String.valueOf(nowTs))
                .header(PaymentWebhookController.SIGNATURE_HEADER, validSig)
                .contentType(MediaType.APPLICATION_JSON)
                .content(webhookBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outcome").value("DUPLICATE_IGNORED"));

    // 7. Async outbox saga completes: Order PAID, inventory committed (8 avail / 0 reserved),
    //    and Alice receives both ORDER_CONFIRMATION and PAYMENT_RECEIPT notifications
    waitUntilOrderStatus(orderId, "PAID", Duration.ofSeconds(10));
    waitUntilStock(skuId, 8, 0, Duration.ofSeconds(10));
    waitUntilNotificationTemplates(
        alice.userId(), List.of("ORDER_CONFIRMATION", "PAYMENT_RECEIPT"), Duration.ofSeconds(10));

    mockMvc
        .perform(
            get("/api/v1/notifications")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2));
  }

  @Test
  void paymentFailedWebhookCompensatesOrderAndReleasesReservedInventory() throws Exception {
    String adminToken = registerAdminAndGetToken("pay.fail.admin@example.com", "10.5.1.1");
    AuthUser buyer = registerAndGetUser("pay.fail.buyer@example.com", "10.5.1.2");

    String categoryId = createCategory(adminToken, "Chairs", "pay-chairs");
    String productId = createProduct(adminToken, categoryId, "pay-ergo-chair", "Ergonomic Chair");
    UUID skuId = createSku(adminToken, productId, "PAY-CHAIR-BLK", 45000, "USD");
    restock(adminToken, skuId, 10);

    addToCart(buyer.token(), skuId, 3);
    UUID orderId = placeOrder(buyer.token());

    MvcResult intentRes =
        mockMvc
            .perform(
                post("/api/v1/payments/intents")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyer.token())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"orderId": "%s"}
                        """.formatted(orderId)))
            .andExpect(status().isCreated())
            .andReturn();
    String providerPaymentId =
        objectMapper
            .readTree(intentRes.getResponse().getContentAsString())
            .get("providerPaymentId")
            .asString();

    String failWebhookBody =
        """
        {"eventId":"evt_pay_fail_%s","providerPaymentId":"%s","eventType":"PAYMENT_FAILED","failureReason":"INSUFFICIENT_FUNDS"}
        """
            .formatted(orderId, providerPaymentId)
            .trim();
    long ts = Instant.now().getEpochSecond();
    String sig =
        WebhookSignatureVerifier.sign(paymentProperties.webhookSecret(), ts, failWebhookBody);

    mockMvc
        .perform(
            post("/api/v1/webhooks/payments")
                .header(PaymentWebhookController.TIMESTAMP_HEADER, String.valueOf(ts))
                .header(PaymentWebhookController.SIGNATURE_HEADER, sig)
                .contentType(MediaType.APPLICATION_JSON)
                .content(failWebhookBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outcome").value("PROCESSED"))
        .andExpect(jsonPath("$.paymentStatus").value("FAILED"));

    waitUntilOrderStatus(orderId, "CANCELLED", Duration.ofSeconds(10));
    waitUntilStock(skuId, 10, 0, Duration.ofSeconds(10));
    waitUntilNotificationTemplates(
        buyer.userId(), List.of("ORDER_CONFIRMATION", "ORDER_CANCELLED"), Duration.ofSeconds(10));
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

  private void waitUntilStock(UUID skuId, int expectedAvailable, int expectedReserved, Duration timeout)
      throws InterruptedException {
    long deadline = System.nanoTime() + timeout.toNanos();
    while (System.nanoTime() < deadline) {
      StockSnapshot stock = inventoryPort.findStock(skuId).orElseThrow();
      if (stock.availableQty() == expectedAvailable && stock.reservedQty() == expectedReserved) {
        return;
      }
      Thread.sleep(50);
    }
    StockSnapshot finalStock = inventoryPort.findStock(skuId).orElseThrow();
    assertThat(finalStock.availableQty()).isEqualTo(expectedAvailable);
    assertThat(finalStock.reservedQty()).isEqualTo(expectedReserved);
  }

  private void waitUntilNotificationTemplates(
      UUID userId, List<String> expectedTemplates, Duration timeout) throws InterruptedException {
    long deadline = System.nanoTime() + timeout.toNanos();
    while (System.nanoTime() < deadline) {
      List<String> templates =
          notificationQueryPort.findByUserId(userId).stream()
              .map(NotificationRecord::template)
              .toList();
      if (templates.containsAll(expectedTemplates)) {
        return;
      }
      Thread.sleep(50);
    }
    List<String> finalTemplates =
        notificationQueryPort.findByUserId(userId).stream()
            .map(NotificationRecord::template)
            .toList();
    assertThat(finalTemplates).containsAll(expectedTemplates);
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
                        {"email": "%s", "password": "Password123!", "fullName": "Pay User"}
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
                          "description": "Payment saga integration test product",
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

  private UUID placeOrder(String token) throws Exception {
    MvcResult res =
        mockMvc
            .perform(
                post("/api/v1/orders")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header(OrderController.IDEMPOTENCY_KEY_HEADER, "pay-it-" + UUID.randomUUID())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "shippingAddress": {
                            "recipientName": "Saga Buyer",
                            "line1": "101 Webhook Blvd",
                            "city": "Amsterdam",
                            "postalCode": "1012 JS",
                            "countryCode": "NL"
                          }
                        }
                        """))
            .andExpect(status().isCreated())
            .andReturn();
    return UUID.fromString(
        objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString());
  }
}
