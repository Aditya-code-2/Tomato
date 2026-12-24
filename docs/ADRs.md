# Architecture Decision Records (ADRs) — Tomato Live

## ADR-001: Modular Monolith Before Microservices
- **Status**: Accepted
- **Context**: Building a food delivery backend with strict transactional invariants (orders, payments, dispatch capacity) under a rapid phased roadmap.
- **Decision**: Build a single Spring Boot 3.3.10 modular monolith (`auth`, `customer`, `restaurant`, `order`, `payment`, `rider`, `dispatch`, `tracking`, `support`, `admin`, `eval`) with clean package boundaries.
- **Consequences**: Strong local ACID transactions across orders/payments/outbox, simple local ops, and straightforward future extraction of high-scale modules (especially the **Tracking Gateway** and **Dispatch Workers**) when traffic justifies it.

## ADR-002: RabbitMQ Over Apache Kafka for Delivery Dispatch
- **Status**: Accepted
- **Context**: Dispatch requires task-queue semantics: competing consumers, per-offer delayed expiration (`30s` TTL), retries (`10s` backoff), and dead-letter queues (DLQ).
- **Decision**: Use RabbitMQ (`dispatch.exchange`, fixed-TTL retry/expiry queues, `dispatch.dlq`) instead of introducing Kafka prematurely.
- **Consequences**: Simpler ops and native per-task DLX/retry routing. Kafka remains a viable future addition solely if high-volume analytics/event-replay pipelines emerge.

## ADR-003: Server-Sent Events (SSE) + Redis Pub/Sub Over WebSockets
- **Status**: Accepted
- **Context**: Live order tracking is predominantly **server → customer** unidirectional push; rider GPS pings arrive via authenticated REST (`POST /api/riders/:id/location`).
- **Decision**: Use HTTP SSE (`GET /api/orders/:id/track`) with Redis Pub/Sub channels (`track:order:{orderId}`) and ref-counted subscriptions in `SseConnectionHub`.
- **Consequences**: Seamless HTTP/Nginx proxying (`proxy_buffering off`), automatic browser reconnection, zero sticky-session requirement across instances. Note: Tomcat `SseEmitter` caps at `8192` conns/node by default; reactive Netty/WebFlux gateway nodes reduce node count at 500k sockets.

## ADR-004: Hybrid MySQL 8 (ACID) + Redis GEO (Hot Ephemeral State)
- **Status**: Accepted
- **Context**: 5-second GPS pings generate high write churn that would saturate transactional InnoDB storage and indexes if written directly to MySQL.
- **Decision**: Store active rider coordinates, freshness timestamps (`60s` stale rule), and capacity cache exclusively in Redis GEO/Hashes; persist only orders, assignments, payments, and business-critical events in MySQL.
- **Consequences**: Zero MySQL writes on GPS pings, millisecond radius queries (`2 → 4 → 7 → 10 → 15 km`), while preserving strict transactional correctness for assignments and payments.

## ADR-005: Transactional Outbox + Dual-Lock Dispatch Concurrency
- **Status**: Accepted
- **Context**: Concurrent workers, duplicate queue messages, and simultaneous offer acceptance/expiry must never double-assign an order or violate rider capacity.
- **Decision**: Write `ORDER_READY` / `ORDER_ASSIGNED` / `PAYMENT_SUCCEEDED` into `outbox_events` inside the business transaction; relay asynchronously via `OutboxRelay` (`FOR UPDATE SKIP LOCKED` on MySQL 8, auto-fallback to `FOR UPDATE` on MariaDB 10.4). Enforce strict lock order (`orders → rider_offers → riders`), stored generated column unique guards (`uk_pending_order_offer`, `uk_active_order_assignment`), conditional atomic JPQL capacity updates, and `CHECK (active_deliveries + reserved_offers <= capacity)`.
- **Consequences**: Zero reliance on JVM `synchronized` blocks; safe across horizontally scaled instances and even during Redis lock outages.

## ADR-006: Provider-Independent Grounded AI Support
- **Status**: Accepted
- **Context**: Customer support LLMs must never hallucinate order status, rider location, or ETA.
- **Decision**: Expose 5 strictly read-only, ownership-guarded backend tools (`getOrderDetails`, `getOrderStatus`, `getRiderLocation`, `calculateETA`, `classifyDelay`) behind `LlmClient` (`deterministic` default + `OpenAiCompatibleLlmClient` with fallback).
- **Consequences**: Every status, ETA, and delay classification comes from live DB/Redis facts; unavailable GPS is honestly reported.

## ADR-007: Isolated Role-Based Frontend Portals
- **Status**: Accepted
- **Context**: Customers, kitchens, riders, and ops engineers have completely different workflows, visual urgency, and security postures.
- **Decision**: Ship 4 standalone React + Tailwind portals (`/customer`, `/restaurant`, `/rider`, `/admin`) with dedicated shells and zero shared cross-role navigation bars inside workspaces.
- **Consequences**: Clean mental model per persona, cleaner role isolation, and simpler bundle splitting in future iterations.
