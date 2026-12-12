package com.jei.ecommerce.order.internal.services;

import com.jei.ecommerce.inventory.api.ReservationExpiredEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationExpiryOrderListener {

  private final OrderService orderService;

  @ApplicationModuleListener
  public void onReservationExpired(ReservationExpiredEvent event) {
    log.info("Cancelling pending order {} after stock reservation expiry", event.orderId());
    orderService.cancelIfPendingPaymentOnExpiry(event.orderId());
  }
}
