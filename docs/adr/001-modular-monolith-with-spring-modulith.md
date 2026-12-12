# ADR-001: Modular Monolith Enforced by Spring Modulith

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

An e-commerce backend spans distinct business domains (`identity`, `catalog`, `inventory`, `cart`, `order`, `payment`, `notification`). Splitting these into microservices on day one introduces distributed failure modes, network latency, deployment overhead, and cross-service transaction complexity before team size or independent scaling needs justify it. Conversely, an unstructured "layered monolith" (`controllers/`, `services/`, `repositories/`) tends to degrade into a big ball of mud where any service imports any repository directly and extracting a service later becomes prohibitively expensive.

## Decision

We organize the codebase as a **strictly bounded Modular Monolith** verified automatically on every build by **Spring Modulith 2.2**:

1. **Top-level domain modules:** `identity`, `catalog`, `inventory`, `cart`, `order`, `payment`, and `notification`, plus a minimal `shared` kernel annotated with `@ApplicationModule(type = ApplicationModule.Type.OPEN)`.
2. **Explicit public surface (`api/`):** Each domain module declares `package-info.java` at its root and exposes **only** its `api/` package via `@NamedInterface("api")`, containing narrow port interfaces (`CatalogQueryPort`, `InventoryPort`, `CartPort`, `OrderPort`, `IdentityQueryPort`, `PaymentQueryPort`, `NotificationQueryPort`), immutable DTOs/snapshots, and domain events.
3. **Encapsulated internals (`internal/`):** Every implementation detail lives under `internal/` with clear role separation (`web/`, `services/`, `models/`, `exceptions/`, `utils/`, `repositories/`, `config/`, `clients/`). No module may import another module's JPA entities, Spring Data repositories, or internal services.
4. **Acyclic dependency graph:** Module dependencies form a strict DAG (`payment -> order -> cart/catalog/inventory -> shared`; `notification -> order/identity -> shared`). Cross-module reactions use Spring Modulith domain events rather than reverse dependencies.
5. **Automated enforcement:** `ModularityTests` runs `ApplicationModules.of(EcommerceApplication.class).verify()` during `mvn test` and exports C4 PlantUML diagrams via `Documenter`.

## Consequences

- **Positive:** Single deployable JAR and single PostgreSQL transaction boundary where ACID guarantees are needed (e.g., atomic checkout + inventory reservation + outbox event persistence), while preserving clean service extraction seams if a module such as `catalog` or `notification` ever needs independent scaling.
- **Positive:** Architecture drift is caught at unit-test time rather than code review.
- **Trade-off:** Modules must map internal entities to immutable `api` snapshots (`SkuSnapshot`, `StockSnapshot`, `OrderSummary`) at module boundaries instead of passing JPA entities around, adding a small amount of deliberate mapping boilerplate.
