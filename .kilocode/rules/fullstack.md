# Flash Sale Engine — Full-Stack Engineering Rules (Spring Boot + Angular)

## 1. Repository & Stack Boundaries
- **Backend (Existing & Working):** Java / Spring Boot (REST APIs, Apache Kafka order producer/consumer, Redis atomic inventory & caching). Treat existing Kafka topic schemas and Redis stock-decrement logic as the source of truth.
- **Frontend (New):** Build inside `/frontend` using **Angular** (latest CLI, standalone components, TypeScript strict mode, Tailwind CSS or clean SCSS). Keep backend and frontend separated at the root level.

## 2. Modern Angular Standards
- Use **standalone components** (no `NgModules`), `inject()` for dependency injection, and `provideHttpClient(withFetch())` in `app.config.ts`.
- Manage reactive UI state (live Redis stock counts, countdown timers, async Kafka order status) with **Angular Signals** (`signal()`, `computed()`, `effect()`).
- Use modern built-in template control flow (`@if`, `@for` with `track`, `@switch`) instead of legacy structural directives (`*ngIf`, `*ngFor`).
- Use **Typed Reactive Forms** (`NonNullableFormBuilder`) for any order quantity, user ID, or admin restock inputs.

## 3. Backend-Frontend Contract Rules
- Inspect all Spring Boot `@RestController` endpoints, `@RequestMapping` paths, and request/response DTOs before writing Angular interfaces or `HttpClient` services.
- Match field names, HTTP status codes (e.g., `202 Accepted` for async Kafka queuing vs. `409 Conflict` / `429 Too Many Requests` for sold-out/rate-limited responses), and error payloads verbatim.
- Configure `proxy.conf.json` in `/frontend` (`/api` -> `http://localhost:8080`) and wire it into `angular.json` under `serve.options.proxyConfig` so local API calls work without hardcoded ports.
- If the backend needs `WebMvcConfigurer` CORS rules or an order-status lookup endpoint for Kafka consumer updates, apply minimal, backward-compatible edits in Spring Boot.

## 4. Flash Sale UX & Resilience
- Disable duplicate order submissions while a request is in flight (`isSubmitting` signal).
- Display live remaining Redis inventory and distinct async Kafka order lifecycle states (`QUEUED`, `CONFIRMED`, `SOLD_OUT`, `FAILED`).