# BondX — High-Precision Bond Pricing Engine Submission

- **Problem Number & Title:** Problem 1 – High-Precision Bond Pricing Engine
- **Candidate Name:** Balakrishnan R
- **Institution & Roll Identifier:** College of Engineering Guindy, Anna University | 2023103706
- **GitHub Repository Link:** https://github.com/Balakrishnan255/Yubi-Bond-Pricing-Engine
- **Target Commit Hash:** `4b0dafe3948d4398029cea9340d7bd24b47c3004` (verified release baseline; parent of submission-metadata commit on `master`)

## 1. Problem Definition
Institutional bond pricing requires deterministic decimal math, separate accrual and discounting rules, auditable cash-flow traces, analytical yield sensitivities, demand elasticity analysis, and bounded batch concurrency. Binary floats create rounding drift; naive parallel streams risk heap exhaustion and stalled DB pools.

## 2. Solution Approach with Use Case
BondX pairs a Java 21 deterministic kernel (`com.bondx`) with Spring Boot 3.5, PostgreSQL 17, Flyway, and React/TypeScript.

- **Day-Count & Schedules (`daycount`, `schedule`):** Evaluates 16dp `BigDecimal` year fractions (`DECIMAL128`, `HALF_EVEN`) across `ACT_360`, `ACT_365_FIXED`, `ACT_ACT_ISDA`, `THIRTY_360_US` (SIA Feb EOM), generating `REGULAR`/`END_OF_MONTH` coupon and bullet-principal flows (`ANNUAL`, `SEMIANNUAL`, `QUARTERLY`, `MONTHLY`).
- **Pricing (`pricing`):** Uses `ch.obermuhlner:big-math` (`2.3.2`) at 40 significant digits (`HALF_EVEN`) for `ANNUAL`, `SEMIANNUAL`, `QUARTERLY`, `MONTHLY`, and `CONTINUOUS` compounding; discounts future flows (`paymentDate > valuationDate`), computes contractual accrued interest, enforces Clean = Dirty - Accrued, rounds once per ISO currency, and records `PricingTrace`.
- **Sensitivity & Elasticity (`sensitivity`, `elasticity`):** Computes Macaulay/modified duration, convexity (8dp), and currency-scaled positive DV01 ($P_{\text{raw}} \cdot D_{\text{mod}} \cdot 0.0001$) from `PricingTrace`. Evaluates $Q = Q_0 (P/P_0)^E$ ($E < 0$) across `ELASTIC`, `UNIT_ELASTIC`, `INELASTIC` regimes via explicit prices or `BondValuationDemandAdapter` dirty prices.
- **Persistence & Docker:** Flyway `V1__initial_schema.sql` manages 7 tables (`ddl-auto: validate`); Compose runs `postgres:17-alpine` (`5433`), non-root `backend:8080`, and `nginx:1.27-alpine` (`3000`).

## 3. User Interface Design
React 19 + Vite + TypeScript offers seven views: Dashboard (health, counts, log), Bond Catalog (pagination, details, guarded updates), Market Data (CSV/JSON import, SHA-256, row errors), Valuation (Clean/Accrued/Dirty cards, PV chart, trace), Sensitivity (duration/DV01/convexity chart), Elasticity (explicit/valuation modes), and Batch (ordered `SUCCESS`/`FAILURE` diagnostics). Zero financial math runs client-side.

## 4. System Architecture & Technical Approach
Immutable records (`com.bondx.model`) feed pure Java engines (`com.bondx.engine`), decoupled from JPA repositories and `/api/v1/*` controllers (`Bond`, `MarketData`, `Pricing`, `Sensitivity`, `Elasticity`, `Batch`, `Health`). `GlobalExceptionHandler` maps validation, CSV `row[n].field`, and `409` errors to `ApiErrorResponse`. `BatchPersistenceSupport` isolates brief DB transactions from parallel CPU execution.

## 5. Invariants, Concurrency & Edge Conditions
- Clean = Dirty - Accrued holds at 40-digit precision; `paymentDate <= valuationDate` flows are excluded (`maturityDate` post-payment yields `0` flows).
- Negative yields satisfy $1 + y/m > 0$ (`-0.50` annual valid; `<= -1.0` rejected `400`). Batch errors isolate as `VALIDATION_ERROR`, preserving order.
- `BatchBondPricingEngine` pairs `ThreadPoolExecutor`, `ArrayBlockingQueue`, `AbortPolicy` (`TASK_REJECTED`), and `ReentrantReadWriteLock` (`lifecycleLock`); `close()` cancels drained futures.

## 6. Empirical Benchmarks & Performance Metrics
JDK `21.0.12`, Windows 11, `12` CPUs, `concurrency = 12` (`Phase13BatchStressRunner`, 3 warmups, 2–10Y schedules; **amortized = batch time / size**, not request latency):

| Size | Seq (ms) | Seq (val/s) | Par (ms) | Par (val/s) | Speedup | Par Amortized (us/val) |
|---:|---:|---:|---:|---:|---:|---:|
| `10` | `44.93` | `222.56` | `34.22` | `292.22` | `1.31x` | `3,422.06` |
| `250` | `641.01` | `390.01` | `174.89` | `1,429.47` | `3.67x` | `699.56` |
| `2,000` | `4,491.66` | `445.27` | `1,633.71` | `1,224.21` | `2.75x` | `816.85` |
| `10,000` | `17,987.17` | `555.95` | `6,822.83` | `1,465.67` | `2.64x` | `682.28` |
| `25,000` | `46,673.02` | `535.64` | `19,768.23` | `1,264.66` | `2.36x` | `790.73` |

- **Live Docker workflow (`localhost:3000` -> Nginx -> Spring Boot -> PostgreSQL 17):** **`1.284 s`** (bond, CSV import, valuation, sensitivity, elasticity, 50-item batch).
- **Prebuilt startup (`docker compose up -d --wait`):** **`22.925 s`** (cold image pulls/uncached downloads unmeasured).
- **Suites:** `168` backend tests passed (`0` failures/errors/skipped; complete Maven `clean package` duration `48.631 s`, not an independently measured test-suite duration). `17` frontend tests passed; combined frontend checks (`test`+`typecheck`+`build`) took `12.680 s`.

## 7. Trade-Off Analysis & Scalability Limits
- **`AbortPolicy` + bounded queue vs. `CallerRunsPolicy`:** Bounds concurrency, limits queued work, and rejects overload via `TASK_REJECTED` instead of blocking callers (`1,243.66 MB` was the observed heap delta in the `25,000`-item parallel benchmark, not a memory limit).
- **Unsupported/deferred:** Irregular stubs, business-day calendars, non-EOM `30/360 US` variants, batch-by-ID/history APIs, `100`-row UI dropdowns, and browser-click tests.

## 8. AI Assistance Audit Log
AI tool used: Google Antigravity. Discovered during AI-assisted development: initial [`frontend/nginx.conf`](frontend/nginx.conf) used static `proxy_pass http://backend:8080;` without a Docker DNS `resolver`, caching `backend`'s IP (`172.18.0.2`). In Phase 13.3 testing, restarting/recreating `backend` assigned `172.18.0.4`, returning **`502 Bad Gateway`** on `/api/`. Diagnosed via logs/`docker inspect`; updated `/api/` to Docker DNS `resolver 127.0.0.11 valid=5s ipv6=off;` (5-second cache TTL) + variable `proxy_pass $backend_upstream;`, rebuilt, and tested backend restart and recreation scenarios successfully.
