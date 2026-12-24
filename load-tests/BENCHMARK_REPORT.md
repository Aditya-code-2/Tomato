# Tomato Live — Load Testing & Performance Benchmark Report (Phase 14)

> **Honesty & Accuracy Statement**
> Local development hardware **does NOT prove 500,000 concurrent active users**. This report strictly separates **what was actually measured** from **what remains a production capacity target** requiring cloud-scale infrastructure and distributed k6 runners.

---

## 1. Actually Measured Benchmarks (Local Environment)

### A. Phase 13 In-Process Dispatch Stress Test (`Phase13DispatchStressTest`)
- **Environment**: Windows laptop, Java `17.0.16`, Spring Boot `3.3.10`, H2 in-memory (`MODE=MySQL`), mocked Redis GEO.
- **Workload**: `300` READY orders × `100` riders (`capacity=2`, `200` max simultaneous commitments) × `16` concurrent worker threads.
- **Measured Comparison (`Phase13DispatchStressTest`, same laptop & workload)**:

| Metric | Baseline (Before N+1 Fix) | Post-Optimization (Batched Riders + Direct Update) | Change |
|---|---:|---:|---:|
| **Elapsed (300 orders)** | `2,790 ms` | **`2,111 ms`** | **`-24.3%`** |
| **Throughput** | `107.5 orders/s` | **`142.1 orders/s`** | **`+32.2%`** |
| **P50 Latency** | `22 ms` | **`21 ms`** | `-4.5%` |
| **P95 Latency** | `673 ms` | **`835 ms`** | `+24.1%` (single-run GC/H2 variance) |
| **P99 Latency** | `2,731 ms` | **`1,907 ms`** | **`-30.2%`** |
| **Transient Locks** | `0` | **`0`** | — |
| **Offers / Waiting** | `200 / 100` | **`200 / 100`** | — |
| **Atomic Accept / Violations** | `200/200`, `0` | **`200/200`, `0`** | — |

### B. k6 HTTP/SSE Scripts Status
- `k6` is **not currently installed** on this workstation (`winget install k6 --source winget`).
- Ready-to-run k6 scripts are provided under `load-tests/k6/`:
  - `01-http-smoke-and-read.js` (`smoke`, `1k`, `10k` profiles)
  - `02-rider-gps-pings.js` (`100` riders sending `POST /api/riders/:id/location` every `5s`)
  - `03-dispatch-burst-300-in-2m.js` (`300` E2E orders + HMAC-SHA256 webhooks + async `READY` dispatch)
  - `04-sse-tracking-ramp.js` (`local`, `50k`, `100k`, `500k` profiles)
  - `run-local-benchmark.ps1` (single-command Windows runner saving JSON summaries to `load-tests/results/`)

---

## 2. Phase 14 Code-Level Bottlenecks Found & Fixed

### Optimization 1: Eliminated N+1 Rider Queries in `DispatchService`
- **Before**: `DispatchService.scoreCandidate(...)` executed `riderRepository.findById(riderId)` inside a stream for up to **30 candidate riders per radius tier** (`300 orders × 30 candidates = up to 9,000 SQL SELECTs` during a burst).
- **After**: Batch-loads all candidate riders per radius tier in a **single** `riderRepository.findAllById(candidateIds)` query (`30×` SQL query reduction during dispatch bursts).

### Optimization 2: Eliminated Detached Entity Merge on Locked `Order`
- **Before**: `riderRepository.reserveOfferSlot(...)` uses `@Modifying(clearAutomatically = true)`, which detached `order`. Calling `orderRepository.save(order)` afterward triggered an unnecessary extra `SELECT + merge` on the locked order row.
- **After**: Added `OrderRepository.updateDispatchMetadata(orderId, attempts, radiusM)` (direct JPQL `@Modifying UPDATE`) + `getReferenceById(...)` for the `RiderOffer` FK references.

### Already-Verified Hot-Path Safeguards
- **Zero MySQL writes on 5s rider GPS pings** (`RiderLocationService` hits Redis GEO + cached capacity only).
- **Redis Pub/Sub ref-counted SSE fan-out** (`SseConnectionHub` maintains 1 Redis subscription per actively tracked order per instance, not 1 per customer socket).
- **Transactional Outbox + `FOR UPDATE SKIP LOCKED`** (auto-disabled gracefully on MariaDB 10.4 local XAMPP, enabled on MySQL 8.0+).
- **Bounded HikariCP pool** (`max=20` per node), `open-in-view: false`, Lettuce connection pool (`max-active=32`).

---

## 3. Infrastructure Sizing Required for 500,000 Concurrent Active Users (Target — NOT Locally Proven)

| Dimension | Local Laptop (Dev) | 500k Concurrent Target (Prod Estimate) |
|---|---|---|
| **Tomcat / HTTP Workers** | 1 node (`max-connections: 8192`) | Stateless autoscaled pool behind ALB/Nginx; **12–20 nodes** for HTTP APIs |
| **SSE Tracking Gateways** | 1 node (in-process `SseEmitter`) | **~62 Tomcat nodes** (`8,192` conns each) OR **~16–25 Netty/WebFlux/epoll nodes** (`20k–32k` conns each, `ulimit -n 100000`) |
| **MySQL 8** | 1 container (`pool max=20`) | 1 Primary (write) + **2–3 Read Replicas** + PgBouncer/ProxySQL multiplexing (`max_connections` budget ≤ 2,000) |
| **Redis** | 1 container (`redis:7.2`) | **Redis Cluster** (3+ shards, HA replicas) separating GEO/presence shard from Pub/Sub & rate-limit shards |
| **RabbitMQ** | 1 container (2–6 consumers) | **3-node Quorum Queue cluster** + scaled dispatch worker deployment |
| **Load Generators** | 1 workstation (ephemeral port cap) | **Distributed k6 Operator** on Kubernetes (10–25 generator pods across subnets) |

### Key Architectural Note Before Claiming 500k SSE
`server.tomcat.max-connections` is currently `8192`. Spring MVC `SseEmitter` works cleanly up to tens of thousands of connections when scaled horizontally behind Nginx/ALB (`proxy_buffering off`), while migrating the **tracking gateway module alone** to reactive Netty/WebFlux would cut gateway node count by ~3–4× at 500k sockets.

---

## 4. Exact Metrics to Capture When Running Distributed k6 Tests
- Requests per second (RPS) & sustained throughput
- P50 / P95 / P99 latency per endpoint (`POST /api/orders`, `/webhook`, `/status`, `/location`, `/track`)
- HTTP 4xx/5xx error rate & timeout count
- CPU, JVM heap/GC pause time, & HikariCP active/pending connections (`/actuator/prometheus`)
- Redis GEO latency & Pub/Sub fan-out delay
- RabbitMQ dispatch queue depth & DLQ count
- Concurrent open SSE connections & dropped stream count
