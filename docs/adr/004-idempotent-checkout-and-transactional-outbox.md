# ADR-004: Idempotent Checkout, Transactional Outbox, and Webhook Saga

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

Checkout and payment confirmation are the most failure-prone paths in e-commerce:

- Mobile/web retries or impatient double-clicks can submit `POST /api/v1/orders` twice simultaneously, risking duplicate orders and double-reserved inventory.
- Payment providers guarantee **at-least-once** webhook delivery, may deliver events out of order, and expose a public HTTP endpoint susceptible to forgery and replay attacks.
- Updating PostgreSQL and then emitting an in-memory event or calling another module asynchronously risks dual-write loss if the JVM crashes between DB commit and downstream side effects.

## Decision

1. **Idempotent checkout with advisory locking (`shared/idempotency/IdempotencyService`):**
   - `POST /api/v1/orders` requires an `Idempotency-Key` header. The service derives a scoped storage key (`SHA-256(userId + ":" + scope + ":" + rawKey)`) and a canonical SHA-256 hash of the request payload.
   - Inside `@Transactional`, `IdempotencyService` acquires a transaction-scoped `pg_advisory_xact_lock(hashtextextended(scopedKey, 0))` so two concurrent identical requests serialize cleanly instead of racing past a read-before-insert check.
   - If the key already exists with the same payload hash, the stored HTTP status and JSON response are replayed with `Idempotency-Replayed: true`. If the payload hash differs, `422 Unprocessable Content` (`IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD`) is returned. `IdempotencyCleanupJob` prunes expired keys hourly in bounded batches.
2. **PostgreSQL Transactional Outbox via Spring Modulith JDBC (`event_publication`):**
   - `CheckoutService` persists the `Order`, reserves inventory, saves the idempotency record, and publishes `OrderPlacedEvent` inside **one** PostgreSQL transaction. Spring Modulith persists the event row in `event_publication` atomically with the business state.
   - Downstream `@ApplicationModuleListener` handlers (`OrderNotificationListener`, `PaymentSagaListener`, `ReservationExpiryOrderListener`) run asynchronously after commit and automatically retry incomplete publications if the process restarts mid-flight.
3. **Hardened payment webhook receiver & compensating saga (`payment`):**
   - `POST /api/v1/webhooks/payments` verifies `X-Webhook-Timestamp` against a ±5 minute replay window and validates `X-Webhook-Signature` (`HMAC-SHA256("<timestamp>.<rawBody>")`) using constant-time `MessageDigest.isEqual`.
   - Event deduplication inserts into `webhook_events (event_id PK)` using `INSERT ... ON CONFLICT (event_id) DO NOTHING`; duplicate deliveries return `200 OK` (`DUPLICATE_IGNORED`) without re-running state transitions.
   - `PAYMENT_SUCCEEDED` publishes `PaymentSucceededEvent` → `PaymentSagaListener` marks the order `PAID` and commits reserved inventory → `OrderPaidEvent` triggers `PAYMENT_RECEIPT`.
   - `PAYMENT_FAILED` publishes `PaymentFailedEvent` → `PaymentSagaListener` cancels the order (`CANCELLED`) and releases reserved stock back to `available_qty` → `OrderCancelledEvent` triggers `ORDER_CANCELLED`.

## Consequences

- **Positive:** Eliminates duplicate orders on concurrent retries (verified by `OrderIT`), guarantees zero lost cross-module events across crashes, and protects webhooks against forgery, tampering, stale replays, and duplicate provider deliveries (verified by `PaymentAndNotificationIT`).
- **Trade-off:** Order confirmation, inventory commit, and notifications after payment webhook receipt are eventually consistent (milliseconds in practice) rather than synchronous within the webhook HTTP response, keeping webhook acknowledgements fast and resilient.
