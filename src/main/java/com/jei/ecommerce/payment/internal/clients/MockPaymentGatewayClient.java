package com.jei.ecommerce.payment.internal.clients;

import com.jei.ecommerce.payment.internal.models.GatewayPaymentIntent;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Deterministic-prefix mock payment gateway simulating Stripe-style payment
 * intents without calling
 * external networks.
 * You can implement your own payment system here.
 */
@Component
public class MockPaymentGatewayClient implements PaymentGateway {

  public static final String PROVIDER_NAME = "mock";
  private static final SecureRandom SECURE_RANDOM = new SecureRandom();

  @Override
  public String providerName() {
    return PROVIDER_NAME;
  }

  @Override
  public GatewayPaymentIntent createPaymentIntent(UUID orderId, long amountMinor, String currency) {
    String suffix = randomToken(12);
    String providerPaymentId = "pi_mock_" + suffix;
    String clientSecret = providerPaymentId + "_secret_" + randomToken(18);
    return new GatewayPaymentIntent(PROVIDER_NAME, providerPaymentId, clientSecret);
  }

  private static String randomToken(int numBytes) {
    byte[] bytes = new byte[numBytes];
    SECURE_RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}
