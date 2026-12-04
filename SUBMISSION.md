# BondX — High-Precision Bond Pricing Engine Submission

## 1. Problem Definition
Institutional bond pricing requires deterministic decimal math, separate accrual and discounting rules, auditable cash-flow traces, analytical yield sensitivities, demand elasticity analysis, and bounded batch concurrency. Binary floats create rounding drift; naive parallel streams risk heap exhaustion and stalled DB pools.

## 2. Solution Approach / Use Case
BondX pairs a pure Java 21 deterministic pricing kernel (`com.bondx`) with Spring Boot 3.5, PostgreSQL 17, Flyway, and a React/TypeScript UI.

- **Day-Count & Schedules (`daycount`, `schedule`):** Evaluates 16-decimal `BigDecimal` year fractions (`DECIMAL128`, `HALF_EVEN`) across `ACT_360`, `ACT_365_FIXED`, `ACT_ACT_ISDA`, and `THIRTY_360_US` (SIA February EOM), building `REGULAR`/`END_OF_MONTH` coupon and bullet-principal schedules (`ANNUAL`, `SEMIANNUAL`, `QUARTERLY`, `MONTHLY`).
- **Pricing (`pricing`):** Uses `ch.obermuhlner:big-math` (`2.3.2`) at 40 significant digits (`HALF_EVEN`) for `ANNUAL`, `SEMIANNUAL`, `QUARTERLY`, `MONTHLY`, and `CONTINUOUS` compounding. Discounts future flows (`paymentDate > valuationDate`) into unrounded dirty price, computes accrued interest on contractual terms, enforces Clean = Dirty - Accrued, rounds once at ISO currency scale, and records `PricingTrace`.
- **Sensitivity & Elasticity (`sensitivity`, `elasticity`):** Derives Macaulay duration, modified duration, convexity (8dp), and currency-scaled positive DV01 ($P_{\text{raw}} \cdot D_{\text{mod}} \cdot 0.0001$) from `PricingTrace`. Separately evaluates $Q = Q_0 (P/P_0)^E$ ($E < 0$) across `ELASTIC`, `UNIT_ELASTIC`, and `INELASTIC` regimes using explicit prices or `BondValuationDemandAdapter` dirty prices.
- **Persistence & Deployment:** Flyway `V1__initial_schema.sql` manages 7 PostgreSQL tables (`ddl-auto: validate`); Compose runs `postgres:17-alpine` (`5433`), non-root `backend:8080`, and `nginx:1.27-alpine` (`3000`).

## 3. UI Design
The React 19 + Vite + TypeScript UI provides seven views: Dashboard (health, totals, session log), Bond Catalog (filtered pagination, details, guarded updates), Market Data (CSV/JSON import, SHA-256, row errors), Valuation (Clean/Accrued/Dirty cards, PV chart, trace), Sensitivity (duration/DV01/convexity chart), Elasticity (explicit/valuation modes, regimes), and Batch (ordered `SUCCESS`/`FAILURE` diagnostics). No financial math executes client-side.

## 4. Architecture / Technical Approach
Immutable domain records (`com.bondx.model`) feed pure Java engines (`com.bondx.engine`), decoupled from Spring Data JPA repositories and `/api/v1/*` controllers (`Bond`, `MarketData`, `Pricing`, `Sensitivity`, `Elasticity`, `Batch`, `Health`). `GlobalExceptionHandler` maps validation, CSV `row[n].field`, and conflict (`409`) errors to sanitized `ApiErrorResponse` JSON. `BatchPersistenceSupport` separates brief read/write transactions from parallel CPU execution.

## 5. Invariants / Concurrency / Edge Conditions
- Clean = Dirty - Accrued holds at 40-digit internal precision; `paymentDate <= valuationDate` flows are excluded (`maturityDate` post-payment convention yields `0` flows).
- Negative yields satisfy $1 + y/m > 0$ (`-0.50` annual valid; `<= -1.0` rejected `400`). Invalid batch items isolate as `VALIDATION_ERROR`, preserving input order.
- `BatchBondPricingEngine` pairs `ThreadPoolExecutor`, `ArrayBlockingQueue`, `AbortPolicy` (`TASK_REJECTED`), and `ReentrantReadWriteLock` (`lifecycleLock`); `close()` cancels drained futures cleanly.

## 6. Empirical Benchmarks
JDK `21.0.12`, Windows 11, `12` CPUs, `concurrency = 12` (`Phase13BatchStressRunner`, 3 warmups, 2–10Y schedules; **amortized = batch time / size**, not individual latency):

| Size | Seq (ms) | Seq (val/s) | Par (ms) | Par (val/s) | Speedup | Par Amortized (us/val) |
|---:|---:|---:|---:|---:|---:|---:|
| `10` | `44.93` | `222.56` | `34.22` | `292.22` | `1.31x` | `3,422.06` |
| `250` | `641.01` | `390.01` | `174.89` | `1,429.47` | `3.67x` | `699.56` |
| `2,000` | `4,491.66` | `445.27` | `1,633.71` | `1,224.21` | `2.75x` | `816.85` |
| `10,000` | `17,987.17` | `555.95` | `6,822.83` | `1,465.67` | `2.64x` | `682.28` |
| `25,000` | `46,673.02` | `535.64` | `19,768.23` | `1,264.66` | `2.36x` | `790.73` |

- **Live Docker workflow (`localhost:3000` -> Nginx -> Spring Boot -> PostgreSQL 17):** **`1.284 s`** (bond creation, CSV import, valuation, sensitivity, elasticity, 50-item batch).
- **Prebuilt-image cold startup (`docker compose up -d --wait`):** **`22.925 s`** (cold image pulls/uncached downloads unmeasured).
- **Verification suites:** `168` backend tests passed (`0` failures, `0` errors, `0` skipped; complete Maven `clean package` duration `48.631 s`, not an independently measured test-suite duration). `17` frontend tests passed; combined frontend checks (`npm test`, `npm run typecheck`, `npm run build`) took `12.680 s`.

## 7. Trade-offs / Scalability Limits
- **`AbortPolicy` + bounded queue vs. `CallerRunsPolicy`:** Bounds concurrency, limits queued work, and rejects overload via `TASK_REJECTED` instead of blocking callers (`1,243.66 MB` was the observed heap delta in the `25,000`-item parallel benchmark, not a memory limit).
- **Unsupported/deferred:** Irregular stubs, business-day adjustments, non-EOM `30/360 US` variants, batch-by-ID/valuation history APIs, `100`-row UI dropdowns, and browser-click tests.

## 8. AI Assistance Audit Log
Discovered during AI-assisted development: initial [`frontend/nginx.conf`](frontend/nginx.conf) in Phase 13.2 used static `proxy_pass http://backend:8080;` without a Docker DNS `resolver`, caching `backend`'s IP (`172.18.0.2`). In Phase 13.3 testing, restarting/recreating `backend` assigned `172.18.0.4`, returning **`502 Bad Gateway`** on `/api/`. Diagnosed via logs and `docker inspect`; updated `location /api/` to use Docker DNS `resolver 127.0.0.11 valid=5s ipv6=off;` (5-second cache TTL) with variable `proxy_pass $backend_upstream;`, rebuilt, and tested backend restart and recreation (`down && up -d --wait`) scenarios successfully.
