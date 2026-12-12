# ADR-002: Integer Minor-Unit Money, UUIDv7 Primary Keys, and Keyset Pagination

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

E-commerce systems suffer from subtle, expensive data-modeling bugs when foundational types are chosen carelessly:

- Floating-point types (`double`/`float`) introduce binary rounding errors on currency math, while bare `BigDecimal` columns without currency pairing risk mixing currencies or inconsistent scale rounding.
- Random UUIDv4 primary keys fragment PostgreSQL B-tree primary key indexes under insert load, causing heavy page splits and poor buffer cache locality. Auto-increment `BIGSERIAL` IDs avoid fragmentation but leak business volume and complicate client/outbox pre-generation.
- `OFFSET`/`LIMIT` pagination degrades linearly (`O(N)`) on deep pages and produces duplicate or skipped records when new products or orders are inserted concurrently.

## Decision

1. **Money as integer minor units + ISO-4217 currency (`shared/models/Money`):**
   - All monetary fields (`skus.price_minor`, `orders.subtotal_minor`, `orders.total_minor`, `order_items.unit_price_minor`, `payments.amount_minor`) are stored as `BIGINT` minor units (e.g., `89900` = `$899.00`) paired with a `VARCHAR(3)` currency code (`CHECK (char_length(currency) = 3)` for Hibernate `ddl-auto: validate` compatibility).
   - `Money` is an immutable value object enforcing non-negative bounds and strict currency equality on arithmetic (`add`, `multiply`), eliminating floating-point drift and accidental cross-currency totals.
2. **Time-ordered UUIDv7 primary keys (`shared/utils/UuidV7Generator`):**
   - Entities generate RFC 9562 UUIDv7 IDs in Java (48-bit millisecond timestamp + version `7` + random bits).
   - IDs remain globally unique and unguessable without exposing sequential counts, while maintaining monotonic B-tree append locality in PostgreSQL.
3. **Cursor (keyset) pagination (`shared/web/CursorPage<T>`, `shared/utils/CursorCodec`):**
   - Product search (`GET /api/v1/products`) and order history (`GET /api/v1/orders`) use composite `(created_at DESC, id DESC)` keyset predicates backed by composite B-tree indexes, encoded as opaque URL-safe Base64 cursors (`nextCursor`, `hasMore`).
4. **Immutable schema migrations:**
   - Flyway owns all DDL (`V1`–`V6`); Hibernate runs strictly with `spring.jpa.hibernate.ddl-auto: validate` and `spring.jpa.open-in-view: false`.

## Consequences

- **Positive:** Exact currency arithmetic, index-friendly inserts, constant-time deep pagination without drift, and deterministic UTC timestamps (`Clock.systemUTC()` + `hibernate.jdbc.time_zone: UTC`).
- **Trade-off:** Cursor pagination does not support jumping directly to arbitrary page numbers (e.g., "Page 14"), which is intentional for high-churn catalog and order feeds.
- **Trade-off:** Assigned UUIDv7 IDs on JPA child entities inside `@OneToMany(cascade = CascadeType.ALL)` require flushing through the aggregate root rather than calling `saveAndFlush` directly on the child, which is documented and tested.
