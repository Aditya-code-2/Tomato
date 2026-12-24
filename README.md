# Tomato Live — Production-Grade Food Delivery Platform

A scalable, concurrency-safe food delivery backend and multi-portal React frontend inspired by Swiggy and Zomato. Built with **Java 17**, **Spring Boot 3.3.10**, **MySQL 8 / MariaDB 10.4**, **Redis 7 GEO**, **RabbitMQ 3.13**, and **React 18 + Tailwind CSS**.

---

## Architecture Overview

```mermaid
flowchart LR
    C["Customer Portal (/customer)"] --> NGX["Nginx / API Gateway"]
    K["Kitchen KDS (/restaurant)"] --> NGX
    R["Rider Cockpit (/rider)"] --> NGX
    A["Ops Command (/admin)"] --> NGX

    NGX --> API["Spring Boot 3 Modular Monolith"]
    API --> DB[("MySQL 8 / MariaDB\nACID + Outbox + Flyway")]
    API --> REDIS[("Redis 7\nGEO + Presence + Pub/Sub + Rate Limit")]
    API --> MQ[["RabbitMQ 3.13\nDispatch / Retry / Expiry / DLQ"]]
    MQ --> WRK["Async Dispatch Workers"]
    WRK --> DB
    WRK --> REDIS
    API --> PROM["Prometheus"] --> GRAF["Grafana"]
```

---

## Key Engineering Highlights
- **Concurrency-Safe Async Dispatch**: Restaurant `READY` writes an `ORDER_READY` event to the transactional outbox and returns immediately. RabbitMQ workers search Redis GEO (`2 → 4 → 7 → 10 → 15 km`), batch-load candidates (zero N+1), reserve capacity atomically, and enforce unique DB constraints (`uk_pending_order_offer`, `uk_active_order_assignment`, `chk_riders_load_limit`).
- **Zero MySQL Writes on GPS Pings**: `POST /api/riders/:id/location` writes directly to Redis GEO/Hashes with coordinate validation, out-of-order rejection, and a `60s` stale-offline sweeper.
- **Real-Time SSE Tracking**: `GET /api/orders/:id/track` streams live status, rider GPS, and honest ETA via Redis Pub/Sub ref-counted fan-out (`SseConnectionHub`).
- **Hardened Payment Webhooks**: `POST /api/payments/webhook` verifies HMAC-SHA256 over raw request bytes using constant-time comparison, `±300s` replay tolerance, isolated event-ID claim transactions, and exact amount matching.
- **Grounded AI Support**: `POST /api/support/ask` uses 5 strictly read-only, ownership-checked tools (`getOrderDetails`, `getOrderStatus`, `getRiderLocation`, `calculateETA`, `classifyDelay`) — never invents statuses or coordinates.
- **4 Isolated React Portals**:
  - `/` — Editorial Portal Hub
  - `/customer` — Consumer App (food photography, cart drawer, live SSE map, AI concierge)
  - `/restaurant` — Kitchen Display System (3-column ticket board, dish manager drawer)
  - `/rider` — Delivery Partner Cockpit (radar status, 30s offer cards, 5s GPS stream)
  - `/admin` — Ops Command (health matrix, Redis GEO fleet map, outbox lag, SLA delays)

---

## Exact Mandatory API Contract

| # | Method & Path | Purpose |
|---|---|---|
| 1 | `POST /api/orders` | Create order (supports `Idempotency-Key` header) |
| 2 | `POST /api/orders/:id/status` | Transition order status (backend-enforced state machine + RBAC first) |
| 3 | `POST /api/riders/:id/location` | Ingest 5s rider GPS ping into Redis GEO |
| 4 | `POST /api/riders/:id/offers/:offerId/accept` | Atomically accept offer & reserve capacity |
| 5 | `GET /api/orders/:id` | Fetch order details (ownership checked) |
| 6 | `GET /api/orders/:id/track` | Real-time SSE tracking stream (`text/event-stream`) |
| 7 | `POST /api/eval/actors` | Feature-flagged actor seeding (`EVAL_HOOKS_ENABLED=true`) |
| 8 | `GET /api/riders/:id/offers` | Returns `{ "offers": [{ "offer_id", "order_id" }] }` |
| 9 | `POST /api/payments/webhook` | HMAC-SHA256 verified payment webhook |
| 10 | `POST /api/support/ask` | Grounded AI customer support |

Interactive OpenAPI / Swagger UI: **`/docs`**

---

## Quick Start

### Option A — Full Stack with Docker Compose
```powershell
Copy-Item .env.example .env
docker compose --profile app --profile monitoring up -d --build
```
- Frontend (Nginx + SPA + SSE proxy): `http://localhost:5173`
- Backend API & Swagger: `http://localhost:8080/docs`
- RabbitMQ UI: `http://localhost:15672`
- Prometheus: `http://localhost:9090`
- Grafana: `http://localhost:3000` (`admin` / `tomato_admin_local`)

### Option B — Local Dev (XAMPP MariaDB or Docker MySQL)
1. Start MySQL/MariaDB (`3306` or `3307`), Redis (`6379`), RabbitMQ (`5672`).
2. Start backend:
   ```powershell
   mvn -f backend/pom.xml package -DskipTests
   java -jar backend/target/tomato-live-backend-0.1.0-SNAPSHOT.jar --spring.profiles.active=local
   ```
3. Start frontend:
   ```powershell
   npm --prefix frontend install
   npm --prefix frontend run dev
   ```

---

## Testing & Verification

```powershell
# All 51 unit, integration, concurrency, chaos & 300-order stress tests
mvn -f backend/pom.xml test

# Real MySQL 8 Testcontainers check (requires Docker)
mvn -f backend/pom.xml test -Dtest=Phase13MySqlTestcontainersIT

# Production frontend build
npm --prefix frontend run build
```

### Testing the Payment Webhook (HMAC-SHA256)
Header format: `X-Signature: t=<unix_seconds>,v1=<hex_hmac_sha256_of_ts.raw_body>`
Read secret from `PAYMENT_WEBHOOK_SECRET` (never hardcode secrets in source).

---

## Load Testing & Honest Benchmarks
See **[load-tests/BENCHMARK_REPORT.md](load-tests/BENCHMARK_REPORT.md)** and **`load-tests/k6/`**.
- **Measured (Phase 14 post-optimization in-process H2 stress test, 300 orders × 100 riders × cap 2)**:
  `2,111 ms` elapsed | **`142.1 orders/s`** (`+32.2%` vs baseline) | `P50 21 ms` | `P99 1,907 ms` | **`0` violations / `0` transient locks**.
- **500,000 concurrent active users** is an **architectural capacity target**, NOT proven on a single dev laptop. Production sizing requires Redis Cluster, MySQL read replicas, horizontally scaled SSE gateway nodes (~62 Tomcat OR ~16–25 Netty/WebFlux nodes), and distributed k6 generators.

---

## Documentation & Governance
- **[Architecture Decision Records (ADRs)](docs/ADRs.md)**
- **[Benchmark & Sizing Report](load-tests/BENCHMARK_REPORT.md)**
- **[CI Pipeline](.github/workflows/ci.yml)**
- **[Monitoring Dashboards](monitoring/grafana/dashboards/tomato-live-overview.json)**

## Environment Variables
See [.env.example](.env.example) for the full list (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_HOST`, `RABBITMQ_HOST`, `JWT_SECRET`, `PAYMENT_WEBHOOK_SECRET`, `EVAL_HOOKS_ENABLED`, `LLM_PROVIDER`, `LLM_API_KEY`).

## Known Limitations
- Local XAMPP MariaDB 10.4 lacks `FOR UPDATE SKIP LOCKED`; `OutboxRelay` automatically falls back to `FOR UPDATE` (MySQL 8.0+ uses `SKIP LOCKED`).
- Spring MVC `SseEmitter` defaults to `8192` Tomcat connections/instance; migrating the tracking gateway to reactive Netty/WebFlux is recommended above ~100k concurrent sockets.
- `k6` scripts are provided ready-to-run; local workstation does not have `k6` preinstalled (`winget install k6 --source winget`).
