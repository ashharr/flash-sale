# ⚡ Flash Sale Engine

A high-throughput order-intake service for flash sales, built with **Spring Boot, Java virtual threads, Redis, Kafka and PostgreSQL**.

It is designed around one idea: when thousands of users hit "Buy" in the same second, **the HTTP request path should never touch the database**. Stock is reserved atomically in Redis, orders are handed to Kafka, and PostgreSQL is written to asynchronously at its own pace.

![Java](https://img.shields.io/badge/Java-25-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-6DB33F)
![Redis](https://img.shields.io/badge/Redis-7-DC382D)
![Kafka](https://img.shields.io/badge/Kafka-3.8-231F20)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-336791)
![k6](https://img.shields.io/badge/load%20tested%20with-k6-7D64FF)

---

## Table of contents

1. [Highlights](#highlights)
2. [Architecture](#architecture)
3. [Tech stack](#tech-stack)
4. [Project structure](#project-structure)
5. [Getting started](#getting-started)
6. [Configuration](#configuration)
7. [API reference](#api-reference)
8. [Performance and load testing](#performance-and-load-testing)
9. [Testing](#testing)
10. [Design notes, limitations and roadmap](#design-notes-limitations-and-roadmap)
11. [Troubleshooting](#troubleshooting)

---

## Highlights

- **Oversell-proof inventory**: a single Redis Lua script checks and decrements stock atomically. No locks, no `WATCH`/`MULTI` retry loops.
- **Database-free hot path**: a request costs one Redis round trip (plus a Kafka hand-off for successful reservations). PostgreSQL is never queried while a user waits.
- **Async, durable order pipeline**: orders flow through Kafka (`acks=all`) to a consumer that persists them with manual offset commits.
- **Idempotent persistence**: a unique index on `idempotency_key` plus a pre-insert check means replayed Kafka messages never create duplicate orders.
- **Built for connection storms**: Java virtual threads and a widened Tomcat connection budget.
- **Measured**: ~**21.9k requests/second** at up to **3,000 concurrent virtual users**, **p95 = 105 ms**, **zero unhandled responses** over 2.6 million requests (see [Performance](#performance-and-load-testing)).

---

## Architecture

```mermaid
sequenceDiagram
    autonumber
    participant C as Client (users / k6)
    participant API as Spring Boot API<br/>(Tomcat + virtual threads)
    participant R as Redis
    participant K as Kafka
    participant W as Order worker<br/>(@KafkaListener)
    participant DB as PostgreSQL

    C->>API: POST /orders (productId, quantity, idempotencyKey)
    API->>R: EVAL Lua script (check stock and DECRBY, atomic)
    alt not enough stock
        R-->>API: -1
        API-->>C: 409 OUT_OF_STOCK
    else stock reserved
        R-->>API: remaining stock (0 or more)
        API->>K: send(flash-sale-orders, key = idempotencyKey)
        API-->>C: 202 PROCESSING + trackingId
        K-->>W: OrderCreatedEvent
        W->>DB: exists by idempotency key? if not, INSERT order (PENDING)
        W->>K: manual ACK after DB commit
    end
```

### Request lifecycle

1. **Validate**: `productId`, `quantity >= 1` and `idempotencyKey` are validated with Jakarta Validation; `X-User-Id` is required (in production it would be injected by an API gateway after authentication).
2. **Reserve stock** in Redis via a Lua script (`InventoryService.decrementStock`). The check and the decrement happen in one atomic server-side step.
3. **Reject fast**: if stock is insufficient, return `409 OUT_OF_STOCK` immediately. Nothing else is touched.
4. **Publish** an `OrderCreatedEvent` to the `flash-sale-orders` Kafka topic, keyed by `idempotencyKey`.
5. **Compensate on failure**: if the publish call throws, the reserved stock is returned to Redis (`rollbackStock`) and the API responds `500`.
6. **Acknowledge** the user with `202 Accepted` and a `trackingId`. The order is not yet in the database.
7. **Persist asynchronously**: `OrderWorkerListener` consumes the event, skips it if the idempotency key already exists, otherwise inserts the order with status `PENDING` and acknowledges the Kafka offset **only after the transaction commits**.

### Components

| Component | Class | Responsibility |
|---|---|---|
| REST API | `FlashSaleController` | Validation, orchestration, HTTP status mapping |
| Inventory | `RedisInventoryServiceImpl` | Atomic reserve (Lua) and rollback (`INCRBY`) |
| Lua script | `RedisConfig` | Check-and-decrement as a single Redis operation |
| Event publisher | `KafkaOrderEventPublisher` | Sends order events to Kafka |
| Order worker | `OrderWorkerListener` | Idempotent, transactional persistence with manual ACK |
| Persistence | `Order`, `OrderRepository` | JPA entity and unique indexes on `idempotency_key` and `tracking_id` |

---

## Tech stack

| Layer | Technology |
|---|---|
| Language / runtime | Java 25 (virtual threads enabled) |
| Framework | Spring Boot 4.1.1 (Web MVC, Data JPA, Data Redis, Kafka, Validation) |
| Inventory store | Redis 7 (Lettuce client, connection pooling via commons-pool2) |
| Messaging | Apache Kafka 3.8.0 (KRaft mode, no ZooKeeper) |
| Database | PostgreSQL 16 |
| Build | Maven (wrapper included) |
| Testing | JUnit 5, Mockito, k6 |

---

## Project structure

```
flash-sale/
├── docker-compose.yml            # Postgres, Redis and Kafka (KRaft)
├── stress-test.js                # k6 load test (ramps to 3,000 VUs)
├── pom.xml
└── src/
    ├── main/
    │   ├── java/com/flashsale/engine/
    │   │   ├── EngineApplication.java
    │   │   ├── config/RedisConfig.java                 # Lua script bean
    │   │   ├── controller/FlashSaleController.java     # POST /orders
    │   │   ├── dto/request/OrderRequest.java
    │   │   ├── dto/response/OrderResponse.java
    │   │   ├── inventory/                              # InventoryService + Redis implementation
    │   │   ├── order/                                  # Event, Kafka publisher, Kafka consumer
    │   │   ├── entity/Order.java
    │   │   └── repository/OrderRepository.java
    │   └── resources/application.properties
    └── test/java/com/flashsale/engine/                 # Controller, inventory and context tests
```

---

## Getting started

### Prerequisites

- **JDK 25**
- **Docker** and Docker Compose (for Postgres, Redis and Kafka)
- **k6** (optional, only for load testing): <https://grafana.com/docs/k6/latest/set-up/install-k6/>

Maven does not need to be installed; the wrapper (`mvnw` / `mvnw.cmd`) is included.

### 1. Clone

```bash
git clone https://github.com/ashharr/flash-sale.git
cd flash-sale
```

### 2. Start the infrastructure

```bash
docker compose up -d
```

This starts:

| Service | Container | Port |
|---|---|---|
| PostgreSQL 16 (`flash_sale_db`) | `flash-sale-db` | 5432 |
| Redis 7 | `flash-sale-redis` | 6379 |
| Kafka 3.8.0 (single-node KRaft) | `flash-sale-kafka` | 9092 |

### 3. Seed the stock

The application does not create inventory by itself. Set the stock counter for the sale and product you want to sell:

```bash
docker exec -it flash-sale-redis redis-cli SET flashsale:summer_sale:product:prod_88392:stock 1000
```

The key format is `flashsale:{saleId}:product:{productId}:stock`.

### 4. Run the application

```bash
# macOS / Linux
./mvnw spring-boot:run

# Windows (PowerShell)
.\mvnw.cmd spring-boot:run
```

Or build a jar and run it:

```bash
./mvnw clean package
java -jar target/engine-0.0.1-SNAPSHOT.jar
```

The API listens on **http://localhost:8080**. Hibernate creates the `orders` table on first start (`ddl-auto=update`), and the `flash-sale-orders` topic is auto-created by the broker on first publish.

### 5. Place an order

```bash
curl -i -X POST http://localhost:8080/api/v1/flash-sales/summer_sale/orders \
  -H "Content-Type: application/json" \
  -H "X-User-Id: user_1" \
  -d '{"productId":"prod_88392","quantity":1,"idempotencyKey":"11111111-1111-1111-1111-111111111111"}'
```

PowerShell equivalent:

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/flash-sales/summer_sale/orders `
  -Headers @{ "X-User-Id" = "user_1" } -ContentType "application/json" `
  -Body '{"productId":"prod_88392","quantity":1,"idempotencyKey":"11111111-1111-1111-1111-111111111111"}'
```

### 6. Verify the result

```bash
# Remaining stock in Redis
docker exec -it flash-sale-redis redis-cli GET flashsale:summer_sale:product:prod_88392:stock

# Persisted orders in PostgreSQL
docker exec -it flash-sale-db psql -U postgres -d flash_sale_db \
  -c "SELECT tracking_id, user_id, quantity, status FROM orders ORDER BY id DESC LIMIT 5;"
```

### Stopping and resetting

```bash
docker compose down        # stop containers, keep data
docker compose down -v     # stop containers and wipe Postgres, Redis and Kafka volumes
```

---

## Configuration

All settings live in `src/main/resources/application.properties`. Any property can be overridden with an environment variable using Spring's relaxed binding (for example `SPRING_DATASOURCE_URL`, `SPRING_DATA_REDIS_HOST`, `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `SERVER_PORT`).

### Web server and concurrency

| Property | Value | Why it matters |
|---|---|---|
| `spring.threads.virtual.enabled` | `true` | Request handling runs on virtual threads, so blocking calls (Redis, Kafka) do not tie up scarce platform threads |
| `server.tomcat.max-connections` | `10000` | Lets Tomcat hold many simultaneous connections during a surge |
| `server.tomcat.accept-count` | `1500` | Backlog queue for connections once `max-connections` is reached |

### PostgreSQL

| Property | Value |
|---|---|
| `spring.datasource.url` | `jdbc:postgresql://localhost:5432/flash_sale_db` |
| `spring.datasource.username` / `password` | `postgres` / `password` (matches `docker-compose.yml`; change for any real deployment) |
| `spring.jpa.hibernate.ddl-auto` | `update` |
| `spring.jpa.show-sql` | `false` |
| `logging.level.root` | `WARN` (keeps per-request logging off the hot path) |

### Redis (fast path)

| Property | Value | Notes |
|---|---|---|
| `spring.data.redis.host` / `port` | `localhost` / `6379` | |
| `spring.data.redis.lettuce.pool.max-active` | `50` | Upper bound on pooled connections |
| `spring.data.redis.lettuce.pool.max-idle` | `50` | Keeps connections warm between bursts |

Stock key: `flashsale:{saleId}:product:{productId}:stock`

### Kafka (async pipe)

| Property | Value | Notes |
|---|---|---|
| `spring.kafka.producer.acks` | `all` | Durable producer acknowledgements |
| `spring.kafka.producer.*-serializer` | `StringSerializer` / `JsonSerializer` | Key / value |
| `spring.kafka.consumer.group-id` | `flash-sale-group` | |
| `spring.kafka.consumer.enable-auto-commit` | `false` | Offsets are committed manually |
| `spring.kafka.listener.ack-mode` | `manual` | `acknowledge()` is called only after the DB commit |
| `spring.kafka.consumer.value-deserializer` | `ErrorHandlingDeserializer` wrapping `JsonDeserializer` | Poison messages do not crash the listener |

Topic: `flash-sale-orders`, keyed by `idempotencyKey`.

---

## API reference

### `POST /api/v1/flash-sales/{saleId}/orders`

**Headers**

| Header | Required | Description |
|---|---|---|
| `X-User-Id` | yes | Identity of the buyer (assumed to be injected by an API gateway after authentication) |
| `Content-Type` | yes | `application/json` |

**Body**

| Field | Type | Rules |
|---|---|---|
| `productId` | string | not blank |
| `quantity` | integer | not null, minimum 1 |
| `idempotencyKey` | string | not blank; unique per logical order (a UUID works well) |

**Responses**

| Status | When | Body |
|---|---|---|
| `202 Accepted` | Stock reserved and event published | `{"status":"PROCESSING","message":"Inventory secured. Order is being processed.","trackingId":"track_ab12cd34"}` |
| `409 Conflict` | Requested quantity exceeds available stock | `{"status":"OUT_OF_STOCK","errorCode":"OUT_OF_STOCK","message":"Requested quantity exceeds available inventory."}` |
| `400 Bad Request` | Validation failure or missing `X-User-Id` | Spring default error body |
| `500 Internal Server Error` | Publishing to Kafka failed; reserved stock was returned to Redis | empty |

> A `202` means **inventory is secured**, not that the order row exists yet. The order is written to PostgreSQL asynchronously with status `PENDING`.

---

## Performance and load testing

This was the main goal of the project: keep the service fast and correct while a flash-sale-sized crowd hammers a single endpoint.

### Test setup

The load test lives in [`stress-test.js`](./stress-test.js) and is run with [k6](https://k6.io/).

| Setting | Value |
|---|---|
| Executor | `ramping-vus` (closed model, no think time) |
| Stages | 0 → 500 VUs (30 s), → 1,000 (30 s), → 3,000 (30 s), → 0 (30 s) |
| Total duration | 2 minutes |
| Max VUs | 3,000 |
| Target | `POST /api/v1/flash-sales/summer_sale/orders` |
| Payload | `productId=prod_88392`, `quantity=1`, a **fresh UUID `idempotencyKey` per request** |
| Headers | `X-User-Id: user_<VU number>` |
| Threshold | `http_req_duration: p(95) < 300ms` |
| Check | `handled gracefully`: status must be `202` or `409` |
| Environment | Single Windows machine, k6 and the application stack both on `localhost` (add CPU / RAM here) |

Because VUs fire back-to-back with no sleep, 3,000 VUs generate far more traffic than 3,000 real users would. It is a deliberately aggressive test.

### Results

| Metric | Result |
|---|---|
| Total requests | **2,630,638** |
| Throughput (run-wide average, including ramp stages) | **≈ 21,922 req/s** |
| Peak concurrency | **3,000 VUs** |
| Latency, average | 40.00 ms |
| Latency, median | 30.77 ms |
| Latency, p90 | 85.04 ms |
| **Latency, p95** | **105.38 ms** (threshold: 300 ms, so ~65% under budget) |
| Latency, max | 343.11 ms |
| Iteration duration, avg / p95 | 46.72 ms / 119.16 ms |
| Checks passed | **100%** (2,630,638 of 2,630,638) |
| Responses other than 202/409 | **0** |
| Interrupted iterations | 0 |
| Data received / sent | 561 MB (4.7 MB/s) / 726 MB (6.0 MB/s) |
| Threshold `p(95)<300` | ✅ passed |

<details>
<summary>Raw k6 output</summary>

```
         /\      Grafana   /‾‾/
    /\  /  \     |\  __   /  /
   /  \/    \    | |/ /  /   ‾‾\
  /          \   |   (  |  (‾)  |
 / __________ \  |_|\_\  \_____/

     execution: local
        script: .\stress-test.js
     scenarios: (100.00%) 1 scenario, 3000 max VUs, 2m30s max duration (incl. graceful stop):
              * flash_sale_surge: Up to 3000 looping VUs for 2m0s over 4 stages (gracefulRampDown: 30s, gracefulStop: 30s)

  █ THRESHOLDS
    http_req_duration
    ✓ 'p(95)<300' p(95)=105.38ms

  █ TOTAL RESULTS
    checks_total.......: 2630638 21921.778675/s
    checks_succeeded...: 100.00% 2630638 out of 2630638
    checks_failed......: 0.00%   0 out of 2630638

    ✓ handled gracefully

    HTTP
    http_req_duration....: avg=40ms    min=0s med=30.77ms max=343.11ms p(90)=85.04ms p(95)=105.38ms
    http_req_failed......: 100.00% 2630638 out of 2630638
    http_reqs............: 2630638 21921.778675/s

    EXECUTION
    iteration_duration...: avg=46.72ms min=0s med=36.15ms max=373.76ms p(90)=98.15ms p(95)=119.16ms
    iterations...........: 2630638 21921.778675/s
    vus..................: 15      min=14                 max=2990
    vus_max..............: 3000    min=3000               max=3000

    NETWORK
    data_received........: 561 MB  4.7 MB/s
    data_sent............: 726 MB  6.0 MB/s

running (2m00.0s), 0000/3000 VUs, 2630638 complete and 0 interrupted iterations
flash_sale_surge ✓ [======================================] 0000/3000 VUs  2m0s
```

</details>

### Reading the k6 summary correctly

`http_req_failed` shows **100%**. This is **not** an error rate. By default k6 counts every status outside 200–399 as "failed", and this endpoint intentionally answers `409 Conflict` when stock is gone. Two facts from the output explain it:

- The `handled gracefully` check (status is `202` or `409`) passed on **100%** of requests, so no request returned a `500`, a timeout, or a connection error that reached k6 as a response.
- `202` falls inside k6's default "success" range and `409` does not, so a 100% "failed" rate combined with a 100% passing check means **every response in this run was a `409 OUT_OF_STOCK`**.

In other words, this run measured the **sold-out rejection path**: a surge of buyers arriving after (or almost immediately after) the stock ran out. That is the dominant traffic pattern in a real flash sale, where a small number of units face an enormous number of buyers, so it is the right path to stress. It does **not** measure the Kafka publish and PostgreSQL write path at 20k+ orders per second; see [Next benchmark](#next-benchmark-the-full-order-path) below.

The raw output above comes from `stress-test.js` exactly as committed, which does not set a response callback, so k6's default behaviour applies and every `409` is counted as failed. That is why the figure reads 100%. For cleaner results, and especially for CI/CD pipelines that gate on `http_req_failed` (for example `http_req_failed: ['rate<0.01']`), add this near the top of `stress-test.js` so only real failures (`500`s, timeouts, connection errors) count:

```js
http.setResponseCallback(http.expectedStatuses(202, 409));
```

### How we achieved it

No single trick produced these numbers; they come from keeping the work done per request as small as possible and refusing to let anything slow sit on the request path.

**1. The database is not on the request path.**
A naive implementation would `SELECT ... FOR UPDATE` an inventory row in PostgreSQL for every buyer, serialising all requests behind a row lock and a disk-backed transaction. Here, PostgreSQL is only touched by the Kafka consumer, after the user has already received a response. The request path is bounded by Redis speed, not by database commit speed.

**2. Atomic check-and-decrement in one Redis round trip.**
Stock is reserved with a Lua script executed inside Redis:

```lua
local stock = tonumber(redis.call('get', KEYS[1]))
local qty   = tonumber(ARGV[1])
if stock and qty and stock >= qty then
  return redis.call('decrby', KEYS[1], qty)   -- new remaining stock (>= 0)
else
  return -1                                   -- not enough stock
end
```

Redis executes scripts one at a time, so the read and the write cannot be interleaved by another client. That gives correct "never sell more than we have" semantics without distributed locks, optimistic-locking retries or extra network hops. The operation is O(1).

**3. Sold-out requests are the cheapest requests.**
When stock is gone the controller returns `409` straight after the Lua call. No UUID generation for a tracking id, no event construction, no Kafka send, no database. As soon as inventory runs out, the system **fails fast**: it rejects excess demand at the cheapest possible point instead of queueing it. The effect is **load shedding**, although the trigger is a business rule (no stock left) rather than measured overload. A dedicated load shedder would also reject based on system pressure, such as queue depth or latency.

**4. Virtual threads keep concurrency cheap.**
`spring.threads.virtual.enabled=true` runs each request on a virtual thread. Redis and Kafka calls are blocking calls, and with platform threads thousands of simultaneous waiters would exhaust a thread pool. Virtual threads park while waiting on I/O, so the service keeps simple, readable blocking code and still handles thousands of in-flight requests.

**5. Connection budget sized for the surge.**
`server.tomcat.max-connections=10000` and `accept-count=1500` let the server accept and queue the 3,000-VU ramp instead of refusing connections. Together with the 50-connection Lettuce pool (`commons-pool2` is on the classpath), concurrent requests are not serialised behind a single Redis connection.

**6. Nothing noisy on the hot path.**
`logging.level.root=WARN` and `spring.jpa.show-sql=false` remove per-request log I/O. The payloads are tiny (about 200–300 bytes each way), so the 4–6 MB/s of traffic is not a bottleneck.

**7. Asynchronous persistence with safety nets.**
Kafka absorbs successful reservations and the consumer drains them to PostgreSQL at the database's pace. Correctness is preserved by manual offset commits (acknowledge only after the DB commit), a unique index on `idempotency_key`, and a pre-insert existence check so redelivered events are ignored.

**8. Compensation instead of distributed transactions.**
If publishing to Kafka fails synchronously, the controller returns the reserved units to Redis (`INCRBY`) and responds `500`, so a broker problem does not permanently "eat" inventory.

> These are the design decisions behind the result. The k6 run measures the system as a whole; it was not used to isolate how much each individual decision contributed.

### Reproducing the test

1. Start the stack and the app as described in [Getting started](#getting-started).
2. Seed stock. The amount decides which path you exercise:

   ```bash
   # Realistic flash sale: little stock, huge demand (mostly 409s, like the run above)
   docker exec -it flash-sale-redis redis-cli SET flashsale:summer_sale:product:prod_88392:stock 1000

   # Full pipeline: more stock than the test can sell (mostly 202s, Kafka and Postgres under load)
   docker exec -it flash-sale-redis redis-cli SET flashsale:summer_sale:product:prod_88392:stock 5000000
   ```

3. Run k6 from the repository root:

   ```bash
   k6 run stress-test.js
   ```

   The script imports a UUID helper from `jslib.k6.io`, so the machine running k6 needs internet access.

4. Reset between runs by re-seeding the stock key, and (if you want a clean slate) truncating the `orders` table.

### Next benchmark: the full order path

The natural follow-up is a run with enough stock that most responses are `202`. While it runs, watch:

- **Kafka consumer lag** for group `flash-sale-group` (the consumer inserts one order per record, so lag is expected to build under a 20k+ req/s load and drain afterwards).
- **PostgreSQL write throughput** and connection usage.
- **Final consistency check**: `initial stock − remaining stock in Redis` should equal the number of `202` responses and, once the consumer has drained, the number of rows in `orders`.

---

## Testing

```bash
./mvnw test            # macOS / Linux
.\mvnw.cmd test        # Windows
```

| Test | What it covers |
|---|---|
| `FlashSaleControllerTest` | `202` happy path, `409` out-of-stock (no event published), `500` on Kafka failure with stock rollback verified |
| `InventoryServiceTest` | Service contract behaviour with Mockito |
| `EngineApplicationTests` | Spring context load (requires Postgres, so run `docker compose up -d` first) |

Load testing is covered in [Performance and load testing](#performance-and-load-testing).

---

## Design notes, limitations and roadmap

Honest notes on what this project does and does not do yet:

- **Stock seeding is manual.** There is no admin endpoint or startup seeder; inventory is set directly in Redis.
- **Idempotency is enforced at the consumer, not at the front door.** A client retry that reuses an `idempotencyKey` is de-duplicated in PostgreSQL, but the API would still decrement Redis stock a second time. A `SET NX` on the idempotency key before the decrement would close this gap.
- **Rollback covers synchronous publish failures only.** `KafkaTemplate.send` is asynchronous and the controller does not wait on the returned future, so a broker-side failure after `send` returns would not trigger the Redis rollback. Awaiting the send result (or a send callback that compensates) would tighten this at some latency cost.
- **No dead-letter topic or stock compensation for consumer failures.** If an order can never be persisted, its reserved stock is not returned automatically.
- **Single Kafka partition and single listener by default.** The auto-created topic has one partition, so the consumer is not parallel. Scaling the write side means more partitions plus listener concurrency (and batching inserts).
- **Single Redis instance.** It is the hot-key bottleneck and a single point of failure; Redis persistence settings determine how much of the stock counter could be lost in a crash.
- **No per-user purchase limits.** `X-User-Id` is used for attribution only.
- **Benchmark scope.** The reported run was single-machine (load generator and stack co-located) and exercised the sold-out path. See [Next benchmark](#next-benchmark-the-full-order-path).

### Roadmap

- **Batched persistence.** Enable Kafka consumer batching and Hibernate/JDBC bulk inserts to raise PostgreSQL write throughput: `spring.kafka.listener.type=batch` with a tuned `max-poll-records` on the consumer, and `hibernate.jdbc.batch_size` / `order_inserts` (plus `reWriteBatchedInserts=true` on the JDBC URL) on the database side. Two changes are needed for this to actually help:
    - `Order` currently uses `GenerationType.IDENTITY`, which makes Hibernate fall back to one insert per row. Switch to a sequence-based id (with an allocation size) or use `JdbcTemplate` batch inserts.
    - The per-record `existsByIdempotencyKey` check would cost one query per event, so replace it with `INSERT ... ON CONFLICT (idempotency_key) DO NOTHING` and acknowledge the whole batch after one commit.
- Front-door idempotency (`SET NX` on the key before decrementing stock).
- A dead-letter topic with stock compensation for events that can never be persisted.
- An inventory admin API / startup seeder.
- Testcontainers-based integration tests.
- Metrics (Micrometer / Prometheus) and a Grafana dashboard for consumer lag and latency.

---

## Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| `409 OUT_OF_STOCK` on every request | The stock key is missing or `0`. Seed it (step 3 of [Getting started](#getting-started)) |
| Connection refused to `localhost:9092` / `5432` / `6379` | Containers are not running. `docker compose ps`, then `docker compose up -d` |
| App fails at startup with a Postgres connection error | Postgres is not up yet, or the credentials differ from `docker-compose.yml` |
| `Unsupported class file major version` / compiler errors | Use JDK 25 (`java -version`) |
| Orders return `202` but the `orders` table stays empty | The consumer is lagging or failing; check the application logs and consumer lag for `flash-sale-group` |
| k6 cannot import the UUID helper | The k6 machine needs internet access to reach `jslib.k6.io` |

---

## Author

Built by **Ashhar** — [github.com/ashharr](https://github.com/ashharr)