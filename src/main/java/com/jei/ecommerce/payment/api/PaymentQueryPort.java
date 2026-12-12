package com.jei.ecommerce.payment.api;

import java.util.Optional;
import java.util.UUID;

public interface PaymentQueryPort {

  Optional<PaymentSummary> findByOrderId(UUID orderId);
}
