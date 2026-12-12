package com.jei.ecommerce.payment.internal.clients;

import com.jei.ecommerce.payment.internal.models.GatewayPaymentIntent;
import java.util.UUID;

/** Port abstracting external PSP integration (Stripe, Adyen, or Mock). */
public interface PaymentGateway {

  String providerName();

  GatewayPaymentIntent createPaymentIntent(UUID orderId, long amountMinor, String currency);
}
