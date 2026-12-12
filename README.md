# E-Commerce Platform — Modular Monolith Backend

A production-grade, concurrency-safe e-commerce backend built with **Java 25 LTS**, **Spring Boot 4.2**, **Spring Modulith 2.2**, **PostgreSQL 16**, and **Redis 7**. Designed around strict compile-and-test-enforced module boundaries, ACID inventory reservations, idempotent checkout, a PostgreSQL transactional outbox saga, and full observability.

---

## Architecture Overview

The application is structured as an **acyclic Modular Monolith** across seven bounded domain modules (`identity`, `catalog`, `inventory`, `cart`, `order`, `payment`, `notification`) plus an explicit `shared` kernel. Each domain module exposes only its `api/` package (`@NamedInterface("api")`); internal entities, repositories, and services are strictly encapsulated and verified on every build by [`ModularityTests`](src/test/java/com/jei/ecommerce/ModularityTests.java).

```mermaid
flowchart TB
    Client([HTTP Client / Swagger UI])

    subgraph App["Spring Boot 4.2 Modular Monolith (Java 25 Virtual Threads)"]
        identity["identity\nJWT, Argon2id, Refresh Rotation"]
        catalog["catalog\nProducts, SKUs, Postgres FTS"]
        inventory["inventory\nAtomic Stock & TTL Reservations"]
        cart["cart\nRedis Hash Cart & Guest Merge"]
        order["order\nIdempotent Checkout & State Machine"]
        payment["payment\nHMAC Webhooks & Saga Listener"]
        notification["notification\nIdempotent Outbox Consumer"]
        shared["shared (OPEN)\nMoney, UUIDv7, CursorPage, Idempotency, Metrics"]
    end

    PG[(PostgreSQL 16\nData, Flyway V1-V6,\nModulith Outbox)]
    RD[(Redis 7\nCarts, Token Families,\nRate Limits, Cache)]

    Client --> App

    inventory -. "SkuCreatedEvent" .-> catalog
    cart --> catalog
    cart --> inventory
    order --> cart
    order --> catalog
    order --> inventory
    order -. "ReservationExpiredEvent" .-> inventory
    payment --> order
    payment --> inventory
    notification -. "Order Events" .-> order
    notification --> identity

    App --> PG
    App --> RD
```

> Auto-generated C4 PlantUML component diagrams and the full Checkout → Payment Webhook Outbox sequence diagram are available in [`docs/diagrams/`](docs/diagrams/README.md).

---

## Engineering Highlights & Failure Modes Handled

| Failure Mode / Challenge | How This System Handles It | Reference |
| :--- | :--- | :--- |
| **Flash-sale overselling** | Conditional SQL `UPDATE ... WHERE available_qty >= :qty` + `CHECK (available_qty >= 0)` constraint. Verified by 50 concurrent virtual threads fighting over 5 units (`InventoryConcurrencyIT`). | [ADR-003](docs/adr/003-concurrency-safe-inventory-reservation.md) |
| **Multi-SKU checkout deadlocks** | Reservation lines are sorted in strictly ascending `UUID` order before acquiring PostgreSQL row locks, eliminating circular wait (`InventoryConcurrencyIT`). | [ADR-003](docs/adr/003-concurrency-safe-inventory-reservation.md) |
| **Abandoned checkout stock holds** | Reservations carry a 15-minute TTL; `ReservationExpiryJob` sweeps expired holds with `FOR UPDATE SKIP LOCKED`, restores stock, and triggers order cancellation. | [ADR-003](docs/adr/003-concurrency-safe-inventory-reservation.md) |
| **Double-click / retry checkout** | `Idempotency-Key` protected by PostgreSQL `pg_advisory_xact_lock` + canonical SHA-256 payload hashing; identical retries replay with `Idempotency-Replayed: true`, mismatched payloads return `422`. | [ADR-004](docs/adr/004-idempotent-checkout-and-transactional-outbox.md) |
| **Dual-write / crash mid-saga** | Domain events (`OrderPlacedEvent`, `PaymentSucceededEvent`, `PaymentFailedEvent`, etc.) persist in PostgreSQL's `event_publication` outbox inside the business transaction via Spring Modulith JDBC. | [ADR-004](docs/adr/004-idempotent-checkout-and-transactional-outbox.md) |
| **Forged or replayed webhooks** | Constant-time `HMAC-SHA256` verification over `<timestamp>.<rawBody>`, ±5 minute skew enforcement, and `INSERT ... ON CONFLICT DO NOTHING` deduplication on `webhook_events`. | [ADR-004](docs/adr/004-idempotent-checkout-and-transactional-outbox.md) |
| **Stolen refresh token reuse** | Redis Lua atomic refresh rotation detects reuse of a previously rotated token and immediately revokes the entire token family; logout verifies ownership atomically. | [ADR-005](docs/adr/005-redis-caching-cart-and-rate-limiting.md) |
| **Broken Object Level Auth (BOLA)** | `OwnershipGuard.requireOwnerOrAdmin(...)` guards every order read, order cancel, and payment intent/lookup. | [`OwnershipGuard`](src/main/java/com/jei/ecommerce/shared/security/OwnershipGuard.java) |
| **Redis outage / cache races** | Catalog cache uses `@Cacheable(sync = true)` + graceful `CacheErrorHandler` fallback; cache evictions and cart clears run in `afterCommit()` wrapped in `try/catch`; JWT revocation fails closed (`401`). | [ADR-005](docs/adr/005-redis-caching-cart-and-rate-limiting.md) |
| **Deep pagination drift & float errors** | Composite `(created_at DESC, id DESC)` cursor pagination (`CursorPage<T>`), RFC 9562 UUIDv7 keys, and integer minor-unit `Money` paired with ISO-4217 currency. | [ADR-002](docs/adr/002-money-and-uuidv7-data-modeling.md) |

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Runtime & Framework** | Java 25 LTS (Virtual Threads enabled), Spring Boot `4.2.0`, Spring Modulith `2.2.0` |
| **Persistence** | PostgreSQL `16-alpine`, Spring Data JPA / Hibernate 7 (`ddl-auto: validate`, `open-in-view: false`), Flyway (`V1`–`V6`) |
| **Caching, Cart & Auth State** | Redis `7-alpine` (AOF persistence), `StringRedisTemplate` + atomic Lua scripts |
| **Security & API** | Spring Security (stateless HS256 JWT + Argon2id), RFC 9457 Problem Details, SpringDoc OpenAPI 3 / Swagger UI |
| **Observability** | Spring Boot Actuator (liveness/readiness probes), Micrometer + Prometheus custom business counters, `X-Request-Id` SLF4J MDC, ECS JSON logs in `prod`, Grafana |
| **Testing & CI** | JUnit 5, AssertJ, Mockito, Spring Modulith Verification, Testcontainers (real Postgres 16 + Redis 7), GitHub Actions CI |

---

## Quick Start

### 1. Local Development (2 Commands)

Requires **Docker Desktop** and **JDK 25**.

```bash
# Start PostgreSQL 16 and Redis 7
docker compose up -d

# Run the application with the local profile (Flyway runs migrations V1-V6 automatically)
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

> On Windows PowerShell: `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"`

Once running:
- **Interactive API (Swagger UI):** `http://localhost:8080/swagger-ui.html`
- **Health Probes:** `http://localhost:8080/actuator/health`
- **Prometheus Metrics:** `http://localhost:8080/actuator/prometheus`

### 2. Full Containerized Stack (No Local JDK Required)

Builds the multi-stage, non-root layered JRE 25 image ([`docker/Dockerfile`](docker/Dockerfile)) and starts PostgreSQL, Redis, and the API together:

```bash
cp .env.example .env
docker compose --profile full up --build -d
```

### 3. Optional Observability Stack (Prometheus + Grafana)

```bash
docker compose --profile observability up -d
```

- **Prometheus:** `http://localhost:9090` (scrapes `/actuator/prometheus`, including custom `ecommerce_orders_placed_total`, `ecommerce_orders_cancelled_total`, `ecommerce_inventory_oversell_prevented_total`, `ecommerce_payment_webhooks_processed_total`, `ecommerce_payment_webhooks_rejected_total`)
- **Grafana:** `http://localhost:3000` (default `admin` / `admin`, pre-provisioned with Prometheus datasource)

---

## API Surface Overview

All endpoints are versioned under `/api/v1` and return RFC 9457 `ProblemDetail` payloads on errors.

| Module | Endpoints | Access |
| :--- | :--- | :--- |
| **Identity** | `POST /api/v1/auth/{register,login,refresh,logout}` | Public (rate-limited: 20 req/min/IP) |
| **Profile** | `GET / PATCH /api/v1/users/me` | Authenticated |
| **Catalog (Public)** | `GET /api/v1/categories`, `GET /api/v1/products?q=&category=&minPrice=&maxPrice=&cursor=&limit=`, `GET /api/v1/products/{slug}` | Public (Postgres FTS + Redis cache) |
| **Catalog (Admin)** | `POST /api/v1/admin/categories`, `POST/PATCH/DELETE /api/v1/admin/products/**`, `POST/PATCH /api/v1/admin/products/{id}/skus/**` | `ADMIN` |
| **Inventory** | `GET /api/v1/admin/inventory/{skuId}`, `PATCH /api/v1/admin/inventory/{skuId}/restock` | `ADMIN` |
| **Cart** | `GET/DELETE /api/v1/cart`, `PUT/DELETE /api/v1/cart/items/{skuId}`, `POST /api/v1/cart/merge` | Bearer JWT or `X-Cart-Token` (merge requires JWT) |
| **Orders** | `POST /api/v1/orders` (`Idempotency-Key`, 15 req/min/IP), `GET /api/v1/orders`, `GET /api/v1/orders/{orderId}`, `POST /api/v1/orders/{orderId}/cancel` | Owner or `ADMIN` |
| **Payments** | `POST /api/v1/payments/intents`, `GET /api/v1/payments/orders/{orderId}` | Owner or `ADMIN` |
| **Webhooks** | `POST /api/v1/webhooks/payments` (`X-Webhook-Timestamp`, `X-Webhook-Signature`) | Public HMAC-SHA256 verified |
| **Notifications** | `GET /api/v1/notifications` | Authenticated (own history) |

---

## Testing & Verification

Run the entire verification suite (unit tests, Spring Modulith architecture verification, and Testcontainers integration tests against real PostgreSQL 16 and Redis 7):

```bash
./mvnw verify
```

The suite executes **74 automated tests** (62 Surefire unit & modularity tests + 12 Failsafe Testcontainers integration tests), including:
- **Architecture guardrails (`ModularityTests`):** Verifies zero illegal cross-module dependencies and zero cycles.
- **High-concurrency stock stress (`InventoryConcurrencyIT`):** 50 virtual threads competing for 5 units of stock (zero oversells) + 20 threads reserving reversed SKU pairs (zero deadlocks) + reservation TTL expiry recovery.
- **Idempotent checkout (`OrderIT`):** Concurrent double-click checkout replay, mismatched-payload `422`, BOLA enforcement, and strict order state transitions.
- **End-to-end payment & notification sagas (`PaymentAndNotificationIT`):** Full golden path (`PENDING_PAYMENT` → signed `PAYMENT_SUCCEEDED` webhook → `PAID` + committed inventory + `ORDER_CONFIRMATION` & `PAYMENT_RECEIPT`), failure compensation (`PAYMENT_FAILED` → `CANCELLED` + released inventory + `ORDER_CANCELLED`), tampered signature `401`, stale timestamp `401`, and duplicate webhook deduplication.

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs `./mvnw -B verify` on JDK 25 and verifies the production multi-stage Docker build on every push and pull request.

---

## Architecture Decision Records & Diagrams

- [ADR-001: Modular Monolith Enforced by Spring Modulith](docs/adr/001-modular-monolith-with-spring-modulith.md)
- [ADR-002: Integer Minor-Unit Money, UUIDv7 Primary Keys, and Keyset Pagination](docs/adr/002-money-and-uuidv7-data-modeling.md)
- [ADR-003: Concurrency-Safe Inventory Reservation and Deadlock Prevention](docs/adr/003-concurrency-safe-inventory-reservation.md)
- [ADR-004: Idempotent Checkout, Transactional Outbox, and Webhook Saga](docs/adr/004-idempotent-checkout-and-transactional-outbox.md)
- [ADR-005: Redis for Cart State, Token Rotation, Rate Limiting, and Graceful Caching](docs/adr/005-redis-caching-cart-and-rate-limiting.md)
- [Architecture & Saga Diagrams (`docs/diagrams/`)](docs/diagrams/README.md)
