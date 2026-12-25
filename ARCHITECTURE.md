# Tomato Live — System Architecture (`ARCHITECTURE.md`)

> Technical design document covering system topology, data model, concurrency invariants, real-time streaming, AI tool-calling, failure recovery, and honest engineering trade-offs.

---

## 1. High-Level Architecture Diagram

```mermaid
flowchart TB
    subgraph Clients["4 Role-Isolated React Portals (Vercel)"]
        C["Customer Portal\n/customer"]
        K["Kitchen Display\n/restaurant"]
        R["Rider Cockpit\n/rider"]
        A["Admin Ops\n/admin"]
    end

    subgraph Edge["API Edge / Proxy"]
        PX["Vercel Rewrites / Nginx\n(SPA fallback, SSE unbuffered)"]
    end

    subgraph Backend["Spring Boot 3.3.10 Modular Monolith (Railway / Docker)"]
        AUTH["auth\n(JWT + Refresh Rotation + RBAC)"]
        ORD["order\n(State Machine + Idempotency)"]
        PAY["payment\n(HMAC-SHA256 Webhooks)"]
        RID["rider\n(5s GPS Ingestion + Sweeper)"]
        DISP["dispatch\n(OutboxRelay + Workers)"]
        TRK["tracking\n(SSE Hub + Honest ETA)"]
        SUP["support\n(5 Read-Only AI Tools)"]
        ADM["admin\n(Ops Overview & Delays)"]
    end

    subgraph Data["Persistence & Messaging"]
        MYSQL[("TiDB Cloud / MySQL 8\n18 ACID Tables + Flyway V1")]
        REDIS[("Redis 7\nGEO + Presence + Pub/Sub + Rate Limit")]
        RMQ[["RabbitMQ 3.13 (CloudAMQP)\nDirect Exchange + TTL Retry/Expiry + DLQ"]]
    end

    C & K & R & A --> PX --> Backend
    AUTH & ORD & PAY & ADM --> MYSQL
    RID --> REDIS
    ORD -->|"Transactional Outbox"| MYSQL
    DISP -->|"Polls outbox_events"| MYSQL
    DISP <-->|"order.ready / retry / 30s expiry / dlq"| RMQ
    DISP -->|"GEORADIUS 2→4→7→10→15 km"| REDIS
    TRK <-->|"Pub/Sub track:order:{id}"| REDIS
    SUP --> MYSQL
    SUP --> REDIS
```

### Live Deployment Topology vs Local Development
| Layer | Live Production Demo | Local Development |
|---|---|---|
| Frontend | Vercel (`https://frontend-r16e.vercel.app`) | Vite dev server (`:5173`) or Nginx |
| Backend | Railway Docker (`https://tomato-production-5b5aa1f3.up.railway.app`) | Spring Boot JAR (`:8080`) |
| Relational DB | TiDB Cloud Serverless (MySQL 8 protocol, TLS `VERIFY_IDENTITY`) | Docker MySQL 8.0.39 (`:3307`) or XAMPP |
| Cache / GEO / PubSub | Redis Cloud (30 MB) | Docker Redis 7.2 (`:6379`) |
| Message Broker | CloudAMQP Little Lemur (AMQP over TLS `:5671`) | Docker RabbitMQ 3.13 (`:5672`) |
| Maps & Routing | OpenStreetMap + ArcGIS fallback + Nominatim + OSRM (zero API key) | Same |

---

## 2. Data Model (18 Normalized InnoDB Tables — Flyway `V1`)

```mermaid
erDiagram
    USERS ||--o{ REFRESH_TOKENS : issues
    USERS ||--o| CUSTOMERS : owns
    USERS ||--o{ RESTAURANTS : owns
    USERS ||--o| RIDERS : owns
    RESTAURANTS ||--o{ RESTAURANT_MENU_ITEMS : serves
    CUSTOMERS ||--o{ ORDERS : places
    RESTAURANTS ||--o{ ORDERS : fulfills
    RIDERS ||--o{ ORDERS : assigned
    ORDERS ||--o{ ORDER_ITEMS : contains
    RESTAURANT_MENU_ITEMS ||--o{ ORDER_ITEMS : referenced_by
    ORDERS ||--o{ PAYMENTS : paid_by
    ORDERS ||--o{ RIDER_OFFERS : offered
    RIDERS ||--o{ RIDER_OFFERS : receives
    ORDERS ||--o| RIDER_ASSIGNMENTS : assigned_via
    RIDERS ||--o{ RIDER_ASSIGNMENTS : accepts
    ORDERS ||--o{ DELIVERY_TRACKING_EVENTS : tracks
    ORDERS ||--o{ SUPPORT_CONVERSATIONS : discussed_in
    SUPPORT_CONVERSATIONS ||--o{ SUPPORT_MESSAGES : contains
```

### All 18 Tables & Key Integrity Guards
| Table | Purpose | Critical Constraints / Indexes |
|---|---|---|
| `users` | Auth identities (`CUSTOMER`, `RESTAURANT`, `RIDER`, `ADMIN`) | `uk_users_email`, `uk_users_phone`, `chk_users_role` |
| `refresh_tokens` | Rotating JWT refresh tokens + reuse detection | `uk_refresh_tokens_hash`, `idx_refresh_tokens_family` |
| `customers` | Customer profile & default delivery pin | `uk_customers_user` |
| `restaurants` | Kitchen profile, coordinates, prep SLA, open flag | `chk_restaurants_lat/lng`, `idx_restaurants_open` |
| `restaurant_menu_items` | Dish catalog (price, category, availability, image) | `chk_menu_items_price`, `idx_menu_items_restaurant_avail` |
| `riders` | Rider profile, capacity (`2`), live counters, optimistic `version` | `chk_riders_load_limit (active_deliveries + reserved_offers <= capacity)` |
| `orders` | Order lifecycle (`PLACED → ACCEPTED → READY → PICKED_UP → DELIVERED`) | State machine enforced in `OrderStateMachine` (RBAC checked first) |
| `order_items` | Immutable line-item snapshots at order time | FK to `orders` & `restaurant_menu_items` |
| `payments` | Payment records linked to order & webhook | Verified amount & currency matching |
| `rider_offers` | 30-second delivery offers | **Stored generated column `pending_order_guard` + UNIQUE** (prevents duplicate pending offers per order) |
| `rider_assignments` | Final order-to-rider assignment | **Stored generated column `active_order_guard` + UNIQUE** (prevents double-assignment) |
| `idempotency_keys` | Duplicate `POST /api/orders` protection | `uk_idempotency_actor_endpoint_key` |
| `webhook_events` | Payment webhook deduplication | Unique `provider_event_id` claimed in isolated transaction |
| `delivery_tracking_events` | Business-critical status history (NOT 5s GPS pings) | Ordered by order & timestamp |
| `support_conversations` | Grounded AI chat sessions | Ownership-validated per customer/order |
| `support_messages` | Messages + tool evidence payloads | FK to `support_conversations` |
| `outbox_events` | Transactional Outbox for RabbitMQ relay | `idx` on `(status, available_at, id)` |
| `audit_logs` | Security & operational audit trail | Structured actor/action tracking |

> **Why GPS pings are NOT in MySQL:** Writing 5-second rider pings to InnoDB saturates IOPS and WAL. Active locations live strictly in **Redis GEO** (`GEOADD` / `GEOSEARCH`) + presence hashes with a `60s` stale-offline sweeper.

---

## 3. Critical Concurrency Strategy (Async Dispatch)

1. **Non-blocking `READY` transition:** Restaurant marks `READY` → DB updates `orders.status = 'READY'` and inserts `ORDER_READY` into `outbox_events` **in one ACID transaction**, then returns HTTP `200` immediately.
2. **Transactional Outbox Relay (`OutboxRelay`):**
   - Auto-detects DB engine capabilities on startup:
     - **MySQL 8.0+ / MariaDB 10.6+:** uses `SELECT ... FOR UPDATE SKIP LOCKED`
     - **TiDB Cloud / MariaDB 10.4:** automatically falls back to `FOR UPDATE` (since TiDB reports MySQL 8 metadata but does not support `SKIP LOCKED`)
3. **RabbitMQ Topology (`RabbitMqDispatchConfig`):**
   - `dispatch.order-ready.q` → main competing-consumer dispatch queue
   - `dispatch.retry.10s.q` → fixed `10s` TTL dead-lettered back to `order.ready`
   - `dispatch.offer-expire.30s.q` → fixed `30s` TTL dead-lettered to `dispatch.offer-expire.worker.q`
   - `dispatch.dlq` → poison-message dead-letter queue
4. **Expanding Radius + Batch Read:** Worker queries Redis GEO (`2 → 4 → 7 → 10 → 15 km`), filters online/non-stale riders, batch-loads candidate rows (zero N+1 queries), and creates an offer with `30s` expiry.
5. **Four-Layer Double-Assignment & Capacity Guard:**
   - Consistent row lock order: `orders → rider_offers → riders`
   - Conditional atomic JPQL `UPDATE` checking `status = 'PENDING'` and `(active_deliveries + reserved_offers) < capacity`
   - Engine-level `UNIQUE` guards on stored generated columns (`pending_order_guard`, `active_order_guard`)
   - Engine-level `CHECK ((active_deliveries + reserved_offers) <= capacity)`
   - Zero JVM `synchronized` locks — safe across horizontally scaled replicas and even during temporary Redis outages.

---

## 4. Real-Time Tracking, Payments & Grounded AI

- **SSE Tracking (`GET /api/orders/:id/track`):** Unidirectional push via Spring `SseEmitter` + Redis Pub/Sub (`track:order:{orderId}`) with ref-counted subscriptions in `SseConnectionHub` so customers connected to different backend instances still receive updates. Honest ETA uses rider distance + average speed + prep SLA (never fabricated).
- **Payment Webhooks (`POST /api/payments/webhook`):** Reads raw request bytes, verifies `X-Signature: t=<unix_seconds>,v1=<hex>` using HMAC-SHA256 + constant-time `MessageDigest.isEqual`, enforces `±300s` replay tolerance, claims unique `provider_event_id` in its own short transaction (preventing `UnexpectedRollbackException`), validates exact amount, and transitions order payment status transactionally.
- **Grounded AI Support (`POST /api/support/ask`):** Always invokes 5 strictly read-only, ownership-checked tools before generating a response:
  - `getOrderDetails`, `getOrderStatus`, `getRiderLocation`, `calculateETA`, `classifyDelay`
  - Uses deterministic short display codes (`#TMT-XXXXXX`) and explicitly reports missing rider/GPS data instead of hallucinating.

---

## 5. Key Trade-Offs & Honest Weaknesses

| Decision | Benefit | Trade-Off / Weakness | Mitigation / Next Step |
|---|---|---|---|
| **Modular Monolith vs Microservices** | Strong local ACID tx across orders, payments, outbox; low ops cost | Independent scaling of SSE vs REST is deferred | Clean package boundaries allow extracting `tracking` & `dispatch` workers first |
| **RabbitMQ vs Kafka** | Native per-offer TTL (`30s`), retry backoff (`10s`), and DLQ | Not suited for long-term high-volume analytics replay | Add Kafka only if analytics/event-sourcing volume requires retention |
| **SSE vs WebSockets** | Works cleanly through HTTP/Nginx/Vercel proxies, auto-reconnects | Tomcat default thread/connection ceiling (`8,192`/node) | Move tracking gateway to reactive Netty/WebFlux nodes for 500k sockets |
| **TiDB Cloud Serverless (Free)** | Zero-cost persistent MySQL-compatible cloud DB | `FOR UPDATE SKIP LOCKED` unsupported; higher cross-region latency than colocated RDS | `OutboxRelay` detects TiDB & falls back to `FOR UPDATE`; use colocated managed MySQL 8 in prod |
| **500k Concurrent Users Target** | Architecture is stateless and horizontally shardable | **NOT proven on local/free-tier infra** (single laptop + 512MB/trial cloud) | Requires Redis Cluster, MySQL read replicas, 16–25+ reactive SSE nodes, and distributed k6 testing |
| **Free Nominatim / OSRM Maps** | Zero API key required for demo & live portfolio | Public rate limits under heavy traffic | Self-host OSRM/Nominatim or switch to paid Mapbox/Google Maps in commercial prod |
| **Mock HMAC Payments & Deterministic AI** | Safe, zero-cost, reproducible evaluation & testing | No real money settlement or open-ended LLM dialogue by default | Plug in Razorpay/Stripe checkout + set `OpenAiCompatibleLlmClient` API key |

---

## 6. Capacity Estimates (Distinguishing Metrics)
- **Registered users** ≠ **concurrent HTTP users** ≠ **concurrent WebSocket/SSE connections** ≠ **concurrent active orders** ≠ **GPS events/sec**.
- At **100 active riders** sending GPS every 5s → **`20 writes/s`** to Redis GEO (trivial).
- At **50,000 orders/day** (~0.6 avg, ~5–15 peak orders/s) → single MySQL 8 primary handles writes comfortably; **300 orders / 2 min (`2.5/s`)** measured in-process at **`142.1 orders/s`** (`0` violations).
- At **500,000 concurrent SSE connections** → requires horizontal fleet of tracking gateway instances + Redis Pub/Sub cluster + tuned OS file descriptors (`ulimit -n`), load balancers, and distributed load testing (see [`load-tests/BENCHMARK_REPORT.md`](load-tests/BENCHMARK_REPORT.md)).

For individual architectural decisions, see [`docs/ADRs.md`](docs/ADRs.md).
