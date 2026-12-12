# ADR-003: Concurrency-Safe Inventory Reservation and Deadlock Prevention

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

Flash sales and hot SKUs create intense contention on inventory rows. Naive read-modify-write logic (`findById` → check `qty >= requested` in Java → `save`) fails under concurrent requests and oversells stock. Using naive pessimistic row locks across multi-SKU carts introduces a second failure mode: **database deadlocks** when Transaction A locks SKU-1 then SKU-2 while Transaction B locks SKU-2 then SKU-1. Finally, shoppers who start checkout and abandon payment must not hold stock forever.

## Decision

We model inventory with explicit two-phase accounting (`inventory_items.available_qty` + `inventory_items.reserved_qty` + `stock_reservations`) and enforce invariants at both the SQL and application layers:

1. **Database-level safety net:** `V4__create_inventory.sql` enforces `CHECK (available_qty >= 0)` and `CHECK (reserved_qty >= 0)` plus `UNIQUE (order_id, sku_id)` on `stock_reservations`.
2. **Atomic conditional SQL updates (`InventoryRepository`):**
   - Stock reservation runs a single conditional statement per SKU:
     `UPDATE inventory_items SET available_qty = available_qty - :qty, reserved_qty = reserved_qty + :qty, version = version + 1 WHERE sku_id = :skuId AND available_qty >= :qty`.
   - PostgreSQL takes a row-level lock during the `UPDATE` and evaluates `available_qty >= :qty` against the latest committed row version. If `0` rows are updated, `InventoryService` throws `InsufficientStockException` (`409 Conflict`), rolls back the entire reservation transaction, and increments the `ecommerce.inventory.oversell.prevented` Micrometer counter.
3. **Deterministic lock ordering to eliminate deadlocks:**
   - Before reserving a multi-SKU order, `InventoryService.reserveForOrder` sorts all reservation lines in strictly ascending `UUID` order (`Comparator.comparing(ReservationLine::skuId)`). Every concurrent checkout acquires row locks in the exact same order, making circular wait impossible.
4. **Race-free initialization and restock:**
   - Both `SkuInventoryInitializer` (async listener on `SkuCreatedEvent`) and admin `restock` use single-statement PostgreSQL `INSERT ... ON CONFLICT (sku_id) DO ...` native upserts, avoiding PostgreSQL `25P02` aborted-transaction errors from catching `DataIntegrityViolationException` inside `@Transactional`.
5. **TTL reservation expiry sweeper (`ReservationExpiryJob`):**
   - Reservations carry a 15-minute `expires_at` timestamp (indexed via partial index `WHERE status = 'ACTIVE'`). Every 60 seconds, `ReservationExpiryJob` selects expired holds using `FOR UPDATE SKIP LOCKED`, atomically returns `reserved_qty` back to `available_qty`, marks reservations `EXPIRED`, and emits `ReservationExpiredEvent` so `order` cancels the unpaid order.

## Consequences

- **Positive:** Mathematically prevents overselling and multi-SKU deadlocks without serializing unrelated SKUs behind global locks.
- **Positive:** Verified in `InventoryConcurrencyIT` under real PostgreSQL 16 Testcontainers with 50 virtual threads competing for 5 units (exactly 5 succeed, 45 fail cleanly with `409`, final stock `0` available / `5` reserved) and 20 concurrent threads reserving reversed SKU pairs with zero deadlocks.
- **Trade-off:** Relies on PostgreSQL-specific SQL (`INSERT ... ON CONFLICT`, `FOR UPDATE SKIP LOCKED`), which is acceptable given our intentional PostgreSQL 16 commitment.
