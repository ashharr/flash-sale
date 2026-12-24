# Flash Sale Engine — Angular Frontend + Backend Contract Additions

## Context

- Repo: Spring Boot 4.1.1 backend (Java 25, default port **8080**), Redis atomic stock (Lua), Kafka async order pipeline, PostgreSQL persistence. No frontend exists yet; it will be built in `/frontend`.
- **Verified backend contract** (from code inspection of `FlashSaleController`, DTOs, `InventoryService`, `OrderWorkerListener`, `application.properties`):
  - `POST /api/v1/flash-sales/{saleId}/orders` — header `X-User-Id` (required), body `OrderRequest { productId (not blank), quantity (int, >=1), idempotencyKey (not blank) }` (Jakarta-validated → `400` Spring default body on failure)
  - `202` → `OrderResponse { status:"PROCESSING", message, trackingId }` (`JsonInclude.NON_NULL` → fields omitted when null)
  - `409` → `OrderResponse { status:"OUT_OF_STOCK", errorCode:"OUT_OF_STOCK", message }`
  - `500` → **empty body** (Kafka publish failed; Redis stock was rolled back)
  - Redis key: `flashsale:{saleId}:product:{productId}:stock`; Kafka topic `flash-sale-orders` keyed by `idempotencyKey`; DB row status is `PENDING` once the consumer persists it
  - **Missing today:** CORS config, stock GET, order-status-by-trackingId GET, recent-orders GET
- Demo constants (per README): `saleId=summer_sale`, `productId=prod_88392`.
- **Constraint:** `FlashSaleControllerTest` uses `@InjectMocks` on `FlashSaleController(InventoryService, OrderEventPublisher)`. Do NOT change `FlashSaleController`'s constructor or existing endpoints — all new endpoints go in a **new controller** so existing tests compile untouched.

## Phase 1 — `backend-inspector`

1. Re-verify the contract above against the code; report any discrepancies.
2. **CORS:** add `config/WebConfig.java` (`WebMvcConfigurer`, `addCorsMappings` for `/api/**`, allowed origin `http://localhost:4200`, methods `GET/POST/OPTIONS`, headers `*`). Backward compatible: proxy/same-origin requests carry no `Origin` and are unaffected.
3. **New read-only endpoints** in `controller/FlashSaleQueryController.java` (`@RequestMapping("/api/v1/flash-sales")`), injected with `InventoryService` + `OrderRepository`:
   - `GET /{saleId}/products/{productId}/stock` → `200 StockResponse { saleId, productId, stock: Long|null }` (`null` = key not seeded in Redis)
   - `GET /{saleId}/orders/{trackingId}` → `200 OrderStatusResponse` | `404` (404 = still in-flight, not yet persisted)
   - `GET /{saleId}/orders/recent?limit=20` → `OrderStatusResponse[]` (clamp limit 1..100, newest first)
4. Supporting changes:
   - `dto/response/StockResponse.java`, `dto/response/OrderStatusResponse.java` (records; map `Order` entity fields incl. `createdAt` ISO string)
   - `InventoryService`: add `Long getStock(String saleId, String productId)` (null when key missing); implement in `RedisInventoryServiceImpl`
   - `OrderRepository`: add `Optional<Order> findByTrackingId(String)` and `List<Order> findBySaleIdOrderByCreatedAtDesc(String, Pageable)`
5. **Do not touch:** the Lua decrement script, `OrderWorkerListener`, `FlashSaleController`, or existing DTOs.
6. Report the final exact contract (paths, DTO field names, status codes) back to the coordinator for Phase 2.

## Phase 2 — `angular-builder` (after Phase 1 contract is confirmed)

Scaffold in `/frontend` with Angular CLI (latest, standalone components, strict TS, SCSS, routing, zone-based change detection; non-interactive flags `--style=scss --ssr=false --skip-git --routing`):

1. **Config:** `package.json`, `angular.json` with `serve.options.proxyConfig = "proxy.conf.json"`, `proxy.conf.json` (`/api` → `http://localhost:8080`, `secure:false`), `tsconfig*.json`.
2. **`app.config.ts`:** `provideBrowserGlobalErrorListeners()`, `provideZoneChangeDetection({ eventCoalescing: true })`, `provideRouter(routes)`, `provideHttpClient(withFetch())`.
3. **`src/app/models/flash-sale.models.ts`** (verbatim DTO match): `OrderRequest`, `OrderResponse` (all fields optional — `NON_NULL`), `StockResponse` (`stock: number | null`), `OrderStatusResponse` (`createdAt: string`), `OrderLifecycle = 'QUEUED' | 'CONFIRMED' | 'SOLD_OUT' | 'FAILED'`, `SALE_ID`, `PRODUCT_ID` constants.
4. **`src/app/services/flash-sale.service.ts`** (`providedIn: 'root'`, `inject(HttpClient)`):
   - `getStock(saleId, productId)`, `placeOrder(saleId, userId, body)` with `X-User-Id` header and `observe: 'response'`, `getOrderStatus(saleId, trackingId)` (typed `HttpResponse`, 404 tolerated), `getRecentOrders(saleId, limit)`
   - `responseLog` signal recording every order attempt (timestamp, HTTP status, trackingId, idempotencyKey, message) for the admin debug panel
5. **Pages** (Signals: `signal`, `computed`; template control flow `@if` / `@for` with `track`; no `*ngIf`/`*ngFor`):
   - **SalePage** (`''` route): product showcase with live Redis stock (poll every 2s), countdown timer (`now` signal updated 1s + `computed` time-left), Typed Reactive Form (`NonNullableFormBuilder`: `userId` default `user_1`, `quantity` min 1), one-click **Buy Now** with `isSubmitting` signal double-submit protection (disabled while in-flight/invalid/sold-out), order tracker list: `202`→`QUEUED` then poll `getOrderStatus` every ~1.5s (200→`CONFIRMED` — display DB status `PENDING` as confirmation, 404→keep polling, timeout ~60s→`FAILED`), `409`→`SOLD_OUT`, `500`/transport error→`FAILED`; status chips colored per lifecycle state; `crypto.randomUUID()` for idempotency keys.
   - **AdminPage** (`'admin'` route): live Redis stock inspector (polled), recent persisted orders table (polled, proves the Kafka consumer drained), and the raw recent order HTTP response log from the service.
   - Root `App` component: nav header + `<router-outlet>`.
6. **Styling:** SCSS, flash-sale theme (dark, high-contrast CTA), component styles within CLI budgets.

## Phase 3 — Verification

1. Backend: `.\mvnw.cmd test-compile` → zero errors (existing tests untouched, still compile).
2. Frontend: `npm install` then `ng build` in `/frontend` → zero errors, budgets pass.
3. Optional runtime smoke (documented, not gated): `docker compose up -d`, seed `flashsale:summer_sale:product:prod_88392:stock 1000`, `.\mvnw.cmd spring-boot:run`, `ng serve` → place order → tracker transitions `QUEUED → CONFIRMED`; verify stock decremented and row in `orders`.

## Risks / Notes

- `500` has an empty body — frontend must handle empty error body without crashing.
- `400` returns Spring's default error body — show a generic validation failure message.
- Status-endpoint polling (not SSE/WebSocket) is a deliberate choice: minimal, backward-compatible backend change.
- New GET endpoints are read-only; no impact on the hot path or the Lua script (treated as source of truth).
- `crypto.randomUUID()` requires a secure context — `localhost` qualifies.

## Execution Order

`backend-inspector` (Phase 1) → coordinator confirms contract → `angular-builder` (Phase 2) → coordinator runs Phase 3 verification.
