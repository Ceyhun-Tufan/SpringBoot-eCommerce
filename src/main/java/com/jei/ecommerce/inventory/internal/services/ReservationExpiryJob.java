package com.jei.ecommerce.inventory.internal.services;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Periodically releases expired ACTIVE stock reservations and publishes expiry events. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationExpiryJob {

  private final InventoryService inventoryService;

  @Value("${app.inventory.expiry-batch-size:50}")
  private int batchSize;

  @Scheduled(fixedDelayString = "${app.inventory.expiry-sweep-interval:60s}")
  public int sweepExpiredReservations() {
    List<UUID> expiredOrderIds = inventoryService.findExpiredOrderIds(batchSize);
    int expiredCount = 0;
    for (UUID orderId : expiredOrderIds) {
      try {
        if (inventoryService.expireOrderReservation(orderId)) {
          expiredCount++;
        }
      } catch (RuntimeException ex) {
        log.error("Failed to expire reservation for order {}", orderId, ex);
      }
    }
    if (expiredCount > 0) {
      log.info("Expired {} abandoned stock reservation(s)", expiredCount);
    }
    return expiredCount;
  }
}
