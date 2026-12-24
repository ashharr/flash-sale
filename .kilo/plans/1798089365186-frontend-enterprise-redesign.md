# Frontend Redesign — "Control Ledger" Enterprise UI

## Goal
Redesign the Angular frontend (`frontend/src`) into a production-grade enterprise operations interface for the Flash Sale Engine while preserving **all existing functionality, bindings, data flow, and user-facing messages**. No backend, service, model, route, or component TypeScript logic changes.

## Design Direction

**Mode:** Operate (Impeccable vocabulary) — precision and restraint over persuasion.  
**System name:** **Control Ledger** — a calm, light, instrument-like surface for a system whose real subject is live inventory and an auditable async order pipeline.

**Anti-reference (current UI):** dark developer demo, centered bold hero, neon yellow accent, rounded cards, pill nav. Do not "polish" that look; replace it.

**Rejected defaults:** purple/blue gradients, Inter-everywhere, glassmorphism, icon tiles above headings, nested cards, pill CTAs, oversized gradient "hero number", dark-neon dashboard.

**Design plan:**
- **Palette (named hex):**
  - Paper `#F2F4F7` (app canvas), Surface `#FFFFFF` (panels/inputs), Sunken `#E9EDF2` (table headers, code, tracks)
  - Ink `#0B1B27` (headings, primary button), Ink-2 `#314554`, Muted `#566877` (AA on paper/surface/sunken)
  - Rule `#D5DDE4`, Rule-strong `#AEBBC7`
  - Signal Amber `#9A3F07` / soft `#FFF3E4`; LED `#E79A2E` (non-text indicator only)
  - Focus Cobalt `#1E5BC6`
  - State: Queued/Pending `#7A4B00` on `#FFF4D9` (dot `#D89A00`); Confirmed `#146C43` on `#E7F5ED` (dot `#2E9E63`); Sold out `#92370F` on `#FFF0E6` (dot `#D9642A`); Failed `#A61B1B` on `#FCECEC` (dot `#D64545`)
  - Rules: color carries meaning only. Amber/LED = live/queued signal; rust = inventory exhausted; crimson = failure; green = confirmed. No gradients, no glows.
- **Typography (self-hosted via Fontsource, verified packages):**
  - Display: `Archivo Variable` (600, tracking `-0.025em`, left-aligned) — product/page titles only.
  - Body/UI: `Public Sans Variable` (400/500/600, 15px base, line-height 1.55) — prose, labels, forms, nav, buttons.
  - Data/utility: `IBM Plex Mono` (400/500, tabular-nums, 11–13px) — stock count, countdown, sale/product IDs, keys, tracking IDs, timestamps, chips, table headers/labels. "Mono means machine."
  - Labels/eyebrows: 11px mono uppercase, `0.1em` tracking, muted. No bold 800 headings; sizes stay moderate (`h1` clamp 32–44px; readouts clamp 40–56px).
- **Layout concept:**
  - App bar: 64px sticky surface bar, hairline bottom rule, centered 1200px container, brand mark + uppercase wordmark left, underlined text tabs right (no pills).
  - Sale page: left-aligned editorial header; full-width **two-cell status rail**; then a **5/7 workbench**: order form left, orders ledger right. On mobile: header → rail → form → tracker.
  - Admin page: header; 12-column grid with stock inspector (4 cols) + persisted orders (8 cols); order response log full width (12 cols). Collapses to one column at ≤1000px.
  - Spacing scale: 4/8/12/16/20/24/32/40/48; container 1200px; gutters `clamp(20px, 4vw, 40px)`. Panels use 1px rules, 10px radius, flat with one very subtle shadow (`0 1px 2px rgb(11 27 39 / .05)`). Buttons/inputs 6px radius; chips 4px. No nested cards.
- **Signature element (one place for boldness):** the **live status rail** at the top of the sale page — a hairline-divided instrument band with a large mono stock readout, the "Ends in" countdown, and a slow amber LED pulse indicating live Redis polling. It is the hero because live stock and time-to-close are the product's real signal. Everything around it stays quiet.
- **Real risk taken:** replacing the dark neon demo with a light "paper and instruments" console where mono data readouts, not a marketing hero, dominate. Justified by operator/buyer trust and auditability.

```
[ mark  FLASH SALE ENGINE                          Sale | Admin ]
─────────────────────────────────────────────────────────────────
FLASH SALE — summer_sale
Pro Server Cluster XL
High-throughput flash sale demo backed by Redis + Kafka.
┌ LIVE REDIS STOCK  ●        stock / state ┐┌ ENDS IN  h:mm:ss ┐
├──────────────────────────────────────────┤├──────────────────┤
│ Order form (5 cols)                      ││ Your orders (7)  │
│ User ID [..............]  Qty [  1  ]    ││ [QUEUED] ...     │
│ [ Buy Now                               ]││ message / time   │
└──────────────────────────────────────────┘└──────────────────┘
```

## Constraints / Do-Not-Change
- Do not edit `sale-page.ts`, `admin-page.ts`, `flash-sale.service.ts`, models, routes, config, `proxy.conf.json`, or any backend code.
- Preserve every existing `@if` / `@switch` / `@for`, signal/computed call, form binding, `(ngSubmit)`, track key, role, and visible string:
  - Sale: `Flash Sale — {{ saleId }}`, `Pro Server Cluster XL`, subtitle, `Ends in`, `{{ timeLeft() }}`, `Live Redis stock`, `Not seeded`, seed-key hint with `code`, numeric stock, `Sold out.`, error dash + `{{ stockError() }}`, field labels `User ID` / `Quantity`, button labels `Placing order…` / `Sold out` / `Buy Now`, `Your orders`, `No orders yet — hit Buy Now to start.`, order lifecycle/message/time.
  - Admin: panel headings, key/stock line, persisted-orders hint, error/empty text, table headings, raw response-log entries and empty hint.
- Keep CSS class strings emitted by TS: `.chip`, `.chip-queued`, `.chip-confirmed`, `.chip-sold_out`, `.chip-failed`; keep `.ok`, `.bad`, `.sold-out`, `.not-seeded`, `.status`, `.time`, `.msg` hooks.
- Do not add progress/percentage gauges for stock: the API exposes remaining stock only, not the initial total. Show only real values.
- Do not add a UI component library. Buttons/inputs remain native elements with custom CSS.
- Minimal new structural copy allowed: skip link, admin page `<h1>Sale operations</h1>` + short subtitle, optional accessible labels. All existing copy stays verbatim.

## Tasks (ordered)

### 1. Add self-hosted fonts
- In `frontend`, install `@fontsource-variable/archivo`, `@fontsource-variable/public-sans`, `@fontsource/ibm-plex-mono` (runtime dependencies; OFL).
- Register CSS entries in `frontend/angular.json` `build.options.styles` **before** `src/styles.scss`:
  - `node_modules/@fontsource-variable/archivo/index.css` (`Archivo Variable`)
  - `node_modules/@fontsource-variable/public-sans/index.css` (`Public Sans Variable`)
  - `node_modules/@fontsource/ibm-plex-mono/400.css`, `.../500.css` (`IBM Plex Mono`)
- Verify installed CSS entry paths after install; no Google Fonts network request.

### 2. Rebuild global system in `frontend/src/styles.scss`
- Replace dark `:root` vars with new tokens (colors above; `--font-display`, `--font-body`, `--font-mono`; spacing; radii; `--shadow-panel`; `--focus`; motion durations; `color-scheme: light`).
- Base reset/typography: body paper/ink/Public Sans at 15px; headings Archivo 600 with left-aligned defaults; `code` IBM Plex Mono on sunken background (wrapping long keys, no yellow); tabular numbers where data appears; `::selection`; consistent `:focus-visible` 2px cobalt outline, 2px offset; no outline removal without replacement.
- Shared primitives (keep here so component SCSS stays under the 4 kB warning budget): `.eyebrow`, `.instrument-label`, `.ledger-panel`, `.btn-primary` (with hover/active/disabled/focus-visible), `.chip` + four state classes (mono 11px uppercase, 4px radius, tinted bg, semantic dot via `::before`, subtle border), `.sr-only`.
- Flat visual language: 1px rules, no gradients, no glows, no stacked shadows.

### 3. Shell (`frontend/src/index.html`, `app.html`, `app.scss`)
- `index.html`: add `<meta name="theme-color" content="#F2F4F7">`; leave title/lang/viewport/favicon.
- `app.html`: add skip link → `#main-content`; wrap header content in a 1200px inner container; add small brand mark (three-bar allocation glyph, `aria-hidden`); nav gets `aria-label="Primary"` and `ariaCurrentWhenActive="page"` on links (keep `routerLinkActive`/exact options); add `id="main-content" tabindex="-1"` to `<main>`.
- `app.scss`: sticky surface app bar, 64px desktop / 56px mobile, bottom rule; 13px uppercase Archivo brand; 13px Public Sans nav tabs, muted at rest, ink + 2px bottom indicator when active, ≥44px tap height; visible focus; keep brand+2 tabs fitting at 360px; skip-link hidden until focused.

### 4. Sale page (`sale-page.html`, `sale-page.scss`)
- Markup structure: `.sale-shell` → left-aligned header (eyebrow with small amber tick, `h1`, subtitle max ~56ch) → `.status-band` (stock cell + countdown cell) → `.workbench` (form panel + tracker panel).
- Status band:
  - Stock cell keeps the entire existing `@switch (stockError())` tree, copying exact text/classes; label wraps existing `Live Redis stock` text with an amber LED `<span aria-hidden="true">` that is muted when `stockError() !== null || soldOut() || notSeeded()`. Add `aria-label="Live sale status"` on the band. No fake gauge.
  - Stock readout: IBM Plex Mono 500, `clamp(2.5rem, 4vw, 3.5rem)`, tabular; `Not seeded` and error dash set in smaller mono/muted; `Sold out` state uses rust (`--sold`) not crimson.
  - Countdown cell keeps `role="timer"` (implicit no live announcements), label `Ends in`, derived `{{ timeLeft() }}` in mono tabular, smaller than stock; vertical divider on desktop, horizontal divider when stacked.
  - Seed hint key wraps (`overflow-wrap:anywhere`); hint 13px muted.
- Order form:
  - Panel (`ledger-panel`) padding 24px; fields in a 2-col row (`User ID` flexible, `Quantity` ~120px) collapsing below 560px; labels wrap inputs as before plus `.field-label` span; inputs 44px, white bg, 1px `--rule-strong`, 6px radius, 15px text, inset focus ring; `inputmode="numeric"` on quantity (min/step/validators unchanged).
  - Button keeps `type="submit"`, `[disabled]="buyDisabled()"`, and the existing label branches; custom `.btn-primary` 44px, full width, ink fill, white 14px 600 text, 6px radius, no gradient; disabled state uses sunken bg/muted text with legible contrast; during `isSubmitting()` show an inline CSS spinner (respect reduced motion) beside `Placing order…`.
- Tracker:
  - Panel heading `Your orders` (Archivo 18px), ledger rows separated by hairlines (not individual cards): grid with `.chip` on the left, `.order-meta` center/right (mono tracking ID, `×qty`, `.placed-at` pushed right), `.order-message` below spanning columns; wrap long tracking IDs; subtle row hover; optional 160ms row entrance disabled under reduced motion.
  - Keep the exact empty-state sentence; style it as a quiet ruled empty area with an understated ledger glyph (CSS only).
- Responsive: two-column workbench ≥900px; single column below; status band stacks below 700px; no centered layout anywhere. Ensure no horizontal overflow at 320px.

### 5. Admin page (`admin-page.html`, `admin-page.scss`)
- Header: eyebrow `Flash Sale — {{ saleId }}`, `<h1>Sale operations</h1>`, short factual subtitle; then panels in DOM order: Redis stock inspector, Recent persisted orders, Order response log.
- `:host` becomes a 12-col grid (gap 20px, max-width 1200, gutters): header spans 12; inspector spans 4; recent-orders spans 8; log spans 12. Collapse all to 12 below 1000px.
- Inspector: keep null/number/zero branches and exact copy; key in wrapping mono code; stock value mono 2.25rem (`--sold` at zero) with existing `.sold-out` hook.
- Persisted orders: panel heading/hint unchanged; error styled as an inline alert with crimson left rule; table wrapper horizontally scrollable (`role="region"`, `aria-label`, `tabindex="0"`); sunken header row with 11px mono uppercase labels; 13px rows, 44px min height, hairline row dividers, hover tint; tracking ID mono; Qty right-aligned/tabular; `Status` as a small tag styled via `[attr.data-status]` (PENDING = pending amber; unknown = neutral); Created mono/tabular. Keep `formatCreatedAt` and track keys. Keep `No persisted orders yet.` empty state.
- Response log: keep all entries and `.status .ok/.bad` classes; render rows as compact audit lines with aligned mono timestamp, HTTP badge (green-tinted for 202, crimson-tinted otherwise), tracking ID, and wrapping message; subtle separators; empty hint unchanged. Keep error states legible.
- Reuse `.ledger-panel`, `.eyebrow`, chip/tag tokens; no nested cards.

### 6. Polish pass
- Remove dead rules from replaced SCSS; check selector specificity (component SCSS scoped; global primitives single-class; do not fight global vs element styles).
- Verify focus-visible on every interactive element (nav, inputs, button, skip link, table scroll region).
- `@media (prefers-reduced-motion: reduce)`: disable LED pulse, spinner rotation, row entrance, all transitions.
- Verify color contrast: muted text ≥4.5:1 on paper/surface/sunken; state text ≥4.5:1 on tinted backgrounds; never use LED color for text.
- Check component style budgets; shared primitives stay global. If any component style exceeds 4 kB warning, move shared rules to `styles.scss` rather than raising budgets.

## Validation
- `cd frontend && npm install` then `npm run build` — production build must succeed with no style-budget warnings/errors.
- `npm test` (run non-watch if needed) — existing App spec passes; no TS files should have changed.
- Run `npm start` and verify functionally and visually:
  - Sale states: not seeded (`stock: null`), in stock, stock 0 (Sold out + disabled button + hint), stock API failure; empty orders; submit → QUEUED → CONFIRMED; 409 → SOLD_OUT; server/network error → FAILED; duplicate submit disabled; countdown ticks each second.
  - Admin states: stock null / number / 0; persisted orders empty / error / populated; response log empty / 202 / error entries; polling still refreshes.
- Viewports: 360×800, 768×1024, 1280×900, 1440×900, plus 200% zoom — no horizontal scroll, readable labels, sane wrapping, brand+nav fit.
- Accessibility: keyboard tab order, visible focus, skip link, `aria-current="page"` on active nav, reduced-motion emulation, contrast check via browser devtools/Lighthouse.
- Optional if available: `npx impeccable detect frontend/src` and review findings for slop patterns (gradients, nested cards, pills, overused fonts).
- Final self-critique: one bold element (status rail) only; all other surfaces quiet; no fake metrics; remove any decorative accessory that does not aid comprehension.

## Risks / Notes
- Component style size limits in `angular.json`: 4 kB warning / 8 kB error per component style. Architecture above deliberately keeps shared primitives in `styles.scss`.
- `lifecycleClass()` emits `.chip-*` strings from TS; renaming those classes breaks lifecycle coloring unless TS changes (out of scope). Preserve them.
- Admin DB status is currently `PENDING`; style unknown/future status values with a neutral fallback.
- Fontsource adds self-hosted woff2 assets; load only Archivo/Public Sans variable + IBM Plex Mono 400/500 to keep the bundle lean (`font-display: swap` is built in).
- Redesign is visual/semantic only: no new API calls, polling changes, form validators, or state logic.
