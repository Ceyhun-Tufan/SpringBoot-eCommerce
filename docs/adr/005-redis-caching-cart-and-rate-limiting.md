# ADR-005: Redis for Cart State, Token Rotation, Rate Limiting, and Graceful Caching

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

Several workloads in an e-commerce backend have high read/write churn, short-to-medium lifetimes, and latency sensitivity where PostgreSQL table churn is a poor fit: guest/user shopping carts, refresh token family revocation, per-IP rate limiting, and hot catalog reads. At the same time, Redis introduces operational risks if treated carelessly: cache stampedes, stale cached reads from pre-commit evictions, or Redis outages cascading into PostgreSQL transaction rollbacks.

## Decision

We use **Redis 7** with explicit keyspace prefixes, atomic Lua scripts, and deliberate degradation semantics tailored to each use case:

| Key Pattern | Data Structure & TTL | Consistency & Failure Policy |
| :--- | :--- | :--- |
| `cart:user:{userId}` / `cart:guest:{token}` | Hash (`skuId -> qty`), sliding 30d / 7d TTL | Source of truth for active carts; live prices & stock are hydrated from `catalog.api` and `inventory.api` on read. Checkout clears the cart inside `TransactionSynchronization.afterCommit()` wrapped in `try/catch` so a Redis blip never rolls back a committed order. |
| `auth:rt:family:{familyId}` / `auth:revoked:{jti}` | Hash (`userId`, `tokenHash`) 7d TTL / String remaining JWT TTL | Atomic Lua scripts enforce single-use refresh token rotation, stolen-token reuse detection (revoking the entire family), and ownership-verified logout. `JwtAuthenticationFilter` catches `DataAccessException` and **fails closed (`401`)** so revoked tokens cannot bypass checks during a Redis outage. |
| `rl:auth:{clientIp}` / `rl:checkout:{clientIp}` | String counter, 1m window (Lua atomic `INCR` + `EXPIRE`) | Protects `/api/v1/auth/**` (20 req/min) and `POST /api/v1/orders` (15 req/min). Fails open on Redis outage with a warning log rather than blocking legitimate traffic; `trust-forwarded-for` is disabled in `application-prod.yaml` by default to prevent `X-Forwarded-For` IP spoofing. |
| `cache:catalog:product::{slug}` / `cache:catalog:categories::all` | JSON via `RedisSerializer.json()`, 10m / 30m TTL | Read-through `@Cacheable(sync = true)` prevents cache stampedes. Admin writes evict caches strictly inside `afterCommit()` (wrapped in `try/catch`) to prevent caching uncommitted data or rolling back Postgres commits. `CacheConfig` registers a graceful `CacheErrorHandler` that logs and falls back to PostgreSQL if Redis is unreachable. |

Additionally, Spring Data Redis repository scanning is disabled (`spring.data.redis.repositories.enabled: false`) because all Redis access uses explicit `StringRedisTemplate` operations and Lua scripts.

## Consequences

- **Positive:** Sub-millisecond cart updates, atomic refresh rotation and rate limiting without race conditions, zero cache-eviction/DB-commit race windows, and explicit per-capability failure behavior (fail-closed for auth revocation, graceful fallback for catalog cache).
- **Trade-off:** Redis becomes a required runtime dependency for carts and authentication revocation; running Redis with AOF persistence (`--appendonly yes` in `compose.yaml`) protects in-flight carts and token families across container restarts.
