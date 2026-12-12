# Architecture Diagrams

The PlantUML (`.puml`) files in this directory are exported directly from bytecode by Spring Modulith's `Documenter` via [`ModularityTests`](../../src/test/java/com/jei/ecommerce/ModularityTests.java). Any unauthorized cross-module import or cyclic dependency fails the build before diagrams are generated.

## Module Dependency Graph (Verified Acyclic DAG)

```mermaid
flowchart TB
    shared["shared (OPEN)"]
    identity["identity"]
    catalog["catalog"]
    inventory["inventory"]
    cart["cart"]
    order["order"]
    payment["payment"]
    notification["notification"]

    identity --> shared
    catalog --> shared

    inventory -. "listens: SkuCreatedEvent" .-> catalog
    inventory --> shared

    cart --> catalog
    cart --> inventory
    cart --> shared

    order --> cart
    order --> catalog
    order --> inventory
    order -. "listens: ReservationExpiredEvent" .-> inventory
    order --> shared

    payment --> order
    payment --> inventory
    payment --> shared

    notification -. "listens: OrderPlaced / Paid / Cancelled" .-> order
    notification --> identity
    notification --> shared
```

## Checkout & Payment Outbox Saga

```mermaid
sequenceDiagram
    actor Client
    participant Order as order (CheckoutService)
    participant Idem as shared (IdempotencyService)
    participant Inv as inventory (InventoryPort)
    participant Outbox as Postgres (event_publication)
    participant Pay as payment (WebhookService & Saga)
    participant Notif as notification (Listener)

    Client->>Order: POST /api/v1/orders (Idempotency-Key)
    activate Order
    Order->>Idem: Acquire pg_advisory_xact_lock & check key
    Order->>Inv: reserveForOrder(sortedSkuLines, 15m TTL)
    Inv-->>Order: Reservations ACTIVE (atomic CHECK >= 0)
    Order->>Outbox: Persist Order + OrderPlacedEvent (same tx)
    Order-->>Client: 201 Created (PENDING_PAYMENT)
    deactivate Order
    Note over Order: afterCommit(): clear Redis cart (best-effort)

    Outbox-->>Notif: Async OrderPlacedEvent
    Notif->>Notif: Persist & send ORDER_CONFIRMATION

    Client->>Pay: POST /api/v1/payments/intents
    Pay-->>Client: 201 Created (providerPaymentId)

    Client->>Pay: POST /api/v1/webhooks/payments (HMAC-SHA256)
    Pay->>Pay: Verify timestamp + signature, dedup event_id
    Pay->>Outbox: Update Payment + PaymentSucceededEvent (same tx)
    Pay-->>Client: 200 OK (PROCESSED)

    Outbox-->>Pay: Async PaymentSagaListener
    Pay->>Order: markOrderPaid(orderId) -> OrderPaidEvent
    Pay->>Inv: commitReservation(orderId)

    Outbox-->>Notif: Async OrderPaidEvent
    Notif->>Notif: Persist & send PAYMENT_RECEIPT
```

## Exported Spring Modulith PlantUML Files

| Diagram | Scope |
| :--- | :--- |
| [`components.puml`](components.puml) | Full application C4 component diagram across all 8 modules |
| [`module-shared.puml`](module-shared.puml) | Open `shared` kernel types |
| [`module-identity.puml`](module-identity.puml) | `identity` module boundaries & exports |
| [`module-catalog.puml`](module-catalog.puml) | `catalog` module boundaries & events |
| [`module-inventory.puml`](module-inventory.puml) | `inventory` module ports & listeners |
| [`module-cart.puml`](module-cart.puml) | `cart` module dependencies on `catalog` & `inventory` |
| [`module-order.puml`](module-order.puml) | `order` module ports, dependencies & events |
| [`module-payment.puml`](module-payment.puml) | `payment` module saga dependencies & events |
| [`module-notification.puml`](module-notification.puml) | `notification` module listeners & ports |

### Regenerating Diagrams

Run `ModularityTests` (`./mvnw test -Dtest=ModularityTests`) and copy `target/spring-modulith-docs/*.puml` into `docs/diagrams/`.
