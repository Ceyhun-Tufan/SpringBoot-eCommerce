package com.jei.ecommerce.shared.idempotency;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Periodically prunes expired idempotency key rows in bounded batches. */
@Slf4j
@Component
@RequiredArgsConstructor
public class IdempotencyCleanupJob {

  private final IdempotencyService idempotencyService;

  @Value("${app.idempotency.cleanup-batch-size:500}")
  private int batchSize;

  @Scheduled(fixedDelayString = "${app.idempotency.cleanup-interval:1h}")
  public int pruneExpiredKeys() {
    int deleted = idempotencyService.deleteExpiredBatch(batchSize);
    if (deleted > 0) {
      log.info("Pruned {} expired idempotency key(s)", deleted);
    }
    return deleted;
  }
}
