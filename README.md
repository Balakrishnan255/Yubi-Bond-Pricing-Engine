# BondX — High-Precision Bond Pricing Engine

BondX is an institutional fixed-income pricing, yield sensitivity, demand elasticity, and bounded batch valuation platform built with Java 21, Spring Boot, PostgreSQL 17, Flyway, React, Vite, TypeScript, Nginx, and Docker Compose.

---

## 1. Problem Statement

Retail and naive fixed-income calculators commonly rely on IEEE-754 binary floating-point arithmetic (`double`), conflate accrual day-count rules with yield-discounting rules, omit audit trails from discounted cash flows, or run uncontrolled parallel streams that exhaust memory and database connections under concurrent load.

BondX solves these issues by pairing a deterministic, 40-significant-digit `BigDecimal` pure Java financial kernel with decoupled PostgreSQL persistence, explicit REST validation boundaries, a strongly typed React interface, and containerized one-command execution.

---

## 2. Core Financial Capabilities

- **Catalog Bond Management:** Immutable contractual definitions (`Bond`, `BondTerms`, `CouponConfiguration`) with ISO-4217 currency precision and schedule invariants.
- **CSV Market-Data Ingestion:** All-or-nothing row validation, signed negative-yield support, tenor-to-maturity consistency checks, and deterministic SHA-256 snapshot hashing.
- **Day-Count Engine:** Arbitrary-precision year fractions (`16` decimal output scale, `HALF_EVEN`) across four standard conventions.
- **Cash-Flow Schedule Generator:** Chronological coupon and bullet principal schedules supporting `ANNUAL`, `SEMIANNUAL`, `QUARTERLY`, and `MONTHLY` frequencies (`REGULAR` and `END_OF_MONTH`).
- **Core Bond Pricing Engine:** Clean price, accrued interest, dirty price, and per-cash-flow audit traces (`PricingTrace`) using 40-digit internal `BigDecimal` math (`ch.obermuhlner:big-math`).
- **Yield Sensitivity Analytics:** Analytical Macaulay duration, modified duration, DV01, and convexity computed directly from the pricing trace.
- **Price Elasticity of Demand:** Separate economic demand model ($Q = Q_0 (P / P_0)^E$, $E < 0$) supporting explicit prices or valuation-driven dirty prices.
- **Bounded Batch Engine:** Sequential and bounded-parallel batch execution (`ArrayBlockingQueue` + `AbortPolicy` -> `TASK_REJECTED`), preserving exact input correlation order and isolating per-item errors.

---

## 3. Technology Stack

| Layer | Technologies & Versions |
|---|---|
| **Backend Runtime & Framework** | Java 21, Spring Boot `3.5.16`, Spring Web, Spring Data JPA, Hibernate `6.6.53.Final`, HikariCP, Jakarta Bean Validation |
| **Precision Arithmetic & Benchmarking** | `ch.obermuhlner:big-math` `2.3.2`, OpenJDK JMH `1.37` (`test` scope) |
| **Database & Migrations** | PostgreSQL `17`, Flyway `11.7.2` (`V1__initial_schema.sql`), H2 (`test` scope only) |
| **Frontend Client** | React `19.3.1`, TypeScript `7.0.2`, Vite `8.4.1`, Axios `1.22.0`, Vitest `5.1.2`, Testing Library |
| **Containers & Proxy** | Docker Engine + Docker Compose v2, `postgres:17-alpine`, `eclipse-temurin:21-jdk/jre-alpine`, `node:24-alpine`, `nginx:1.27-alpine` |

---

## 4. Architecture Overview

```mermaid
flowchart LR
    Browser["Browser Client"] -->|"HTTP :3000 (SPA & /api/*)"| Nginx["Nginx Container (:80)"]
    Nginx -->|"Static React Bundle"| SPA["React + Vite + TypeScript"]
    Nginx -->|"Proxy /api/* (DNS 127.0.0.11)"| Controllers["Spring Boot REST Controllers (:8080)"]
    Controllers --> Services["Application Services (@Transactional Boundaries)"]
    Services --> Engines["Pure Java Financial Engines (com.bondx.engine.*)"]
    Services --> Mappers["JPA Entities & Repositories"]
    Mappers -->|"HikariCP + Flyway"| Postgres["PostgreSQL 17 (:5432 internal / :5433 host)"]
```

### Major Modules & Responsibilities

| Module / Directory | Responsibility |
|---|---|
| `com.bondx.model.*` / `com.bondx.validation.*` | Immutable domain records (`Bond`, `BondTerms`, `MarketData`, `ValuationRequest`) and strict invariant validators. |
| `com.bondx.engine.daycount` | Day-count year fraction calculators (`DayCountCalculatorFactory`, 34-digit intermediate `DECIMAL128`, 16dp scale). |
| `com.bondx.engine.schedule` | Contractual coupon and bullet maturity cash-flow generator (`RegularCashFlowScheduleGenerator`). |
| `com.bondx.engine.marketdata` | Structural CSV parser (`CsvMarketDataParser`), row validator, and SHA-256 snapshot builder (`MarketDataSnapshotFactory`). |
| `com.bondx.engine.pricing` | Core valuation engine (`BondPricingEngine`, `DiscountFactorCalculator`, `PresentValueCalculator`, `AccruedInterestCalculator`). |
| `com.bondx.engine.sensitivity` | Analytical duration, DV01, and convexity engine (`YieldSensitivityEngine`). |
| `com.bondx.engine.elasticity` | Constant-elasticity demand model (`PriceElasticityEngine`, `BondValuationDemandAdapter`). |
| `com.bondx.engine.batch` | Bounded `ThreadPoolExecutor` batch engine (`BatchBondPricingEngine`, `BatchProcessingConfig`). |
| `com.bondx.entity` / `repository` / `persistence.mapper` | JPA entities (`NUMERIC` precision columns), Spring Data JPA repositories, and domain mappers. |
| `com.bondx.application.*` / `com.bondx.api.dto.*` | Service orchestration, decoupled batch DB transactions, immutable API request/response records. |
| `com.bondx.controller` / `com.bondx.exception` | Versioned REST endpoints (`/api/v1/*`) and sanitized `GlobalExceptionHandler` (`ApiErrorResponse`). |
| `frontend/src/*` | Feature-based React UI (`pages/`, `features/`, `services/`, `types/`, `components/`, `utils/`). |

---

## 5. Financial Methodology & Mathematical Invariants

### Day-Count Conventions (`com.bondx.model.common.DayCountConvention`)

All calculators operate on `[startDate, endDate)` at `DECIMAL128` (`34` digits) internal precision and round once to `16` decimal places (`HALF_EVEN`):

- **`ACT_360`**: $\text{ActualDays} / 360$.
- **`ACT_365_FIXED`**: $\text{ActualDays} / 365$.
- **`ACT_ACT_ISDA`**: Splits multi-year spans on January 1 and accumulates $\text{DaysInYear}_y / \{365, 366\}$ per calendar year.
- **`THIRTY_360_US`**: US 30/360 with unconditional SIA/Bloomberg February end-of-month adjustment:
  $[360(y_2 - y_1) + 30(m_2 - m_1) + (d_2 - d_1)] / 360$.

### Compounding Conventions & Valuation Responsibilities

`BondTerms.dayCountConvention()` governs **contractual coupon accrual** and **accrued interest**, whereas `ValuationRequest.dayCountConvention()` governs **discount time $t$** from `valuationDate` to each `paymentDate > valuationDate`. Supported `CompoundingConvention` discount factors:

- `ANNUAL` ($m=1$), `SEMIANNUAL` ($m=2$), `QUARTERLY` ($m=4$), `MONTHLY` ($m=12$):
  $$DF(t) = \left(1 + \frac{y}{m}\right)^{-m t}, \quad \text{valid for } 1 + \frac{y}{m} > 0$$
- `CONTINUOUS`:
  $$DF(t) = \exp(-y \cdot t)$$

### Core Bond Valuation Flow & Identities

```mermaid
flowchart TD
    Req["Valuation Request (Bond ID, Date, Direct Yield or Snapshot Quote)"] --> Resolve["Resolve Bond, Terms & Market Yield"]
    Resolve --> Sched["RegularCashFlowScheduleGenerator"]
    Sched --> Filter["Filter Future Flows (paymentDate > valuationDate)"]
    Filter --> DF["DiscountFactorCalculator (big-math 40-digit BigDecimal)"]
    DF --> PV["Sum Unrounded Present Values -> DirtyPrice_raw"]
    Filter --> Accr["AccruedInterestCalculator (Active Period)"]
    PV --> Clean["CleanPrice_raw = DirtyPrice_raw - AccruedInterest_raw"]
    Accr --> Clean
    Clean --> Round["Round Once at Currency Scale (HALF_EVEN) + Build PricingTrace"]
```

- **Settled & Maturity Date Policy:** Flows with `paymentDate <= valuationDate` are excluded as already paid. On `maturityDate` (post-payment convention), `futureCashFlowCount == 0` and clean/dirty/accrued prices are `0`.
- **Rounding Invariant:** Internal values keep `40` significant digits (`HALF_EVEN`). Final monetary amounts round once using `Currency.getDefaultFractionDigits()`.

### Yield Sensitivity (`com.bondx.engine.sensitivity`)

Derived directly from `PricingTrace.entries()` at 40-digit internal precision:
- **Macaulay Duration:** $D_{\text{mac}} = \frac{\sum t_i \cdot PV_i}{P(y)}$ (years, `8` decimal places).
- **Modified Duration:** $D_{\text{mod}} = \frac{D_{\text{mac}}}{1 + y/m}$ for periodic compounding, or $D_{\text{mac}}$ for continuous (`8` decimal places).
- **Convexity:** Analytical second derivative $\frac{1}{P(y)} \frac{d^2 P}{dy^2}$ (`8` decimal places).
- **DV01:** $P_{\text{unrounded}} \times D_{\text{mod, unrounded}} \times 0.0001$, rounded to currency scale, using positive magnitude convention (`POSITIVE_MAGNITUDE_FOR_APPROXIMATE_PRICE_DECREASE_ON_1BP_YIELD_INCREASE`).

### Price Elasticity of Demand (`com.bondx.engine.elasticity`)

Separate microeconomic demand curve evaluated at `40` significant digits (`QUANTITY_OUTPUT_SCALE = 6`, `PERCENTAGE_OUTPUT_SCALE = 8`):

$$Q = Q_0 \left(\frac{P}{P_0}\right)^E \quad (P_0 > 0,\; Q_0 > 0,\; P > 0,\; E < 0)$$

- **Regimes:** `ELASTIC` ($E < -1$), `UNIT_ELASTIC` ($E = -1$), `INELASTIC` ($-1 < E < 0$).
- Reports both exact finite percentage change ($[(P/P_0)^E - 1] \times 100$) and local linear approximation ($E \cdot \%\Delta P$).

### Sequential & Bounded Parallel Batch Processing

```mermaid
flowchart LR
    API["POST /api/v1/batches"] --> ReadTx["Short Read-Only Tx: Load Catalog Bonds & Quotes"]
    ReadTx --> Mode{"Execution Mode?"}
    Mode -->|"SEQUENTIAL"| Seq["Single Thread Loop (Zero Pool Overhead)"]
    Mode -->|"PARALLEL"| Pool["Bounded ThreadPoolExecutor + ArrayBlockingQueue"]
    Pool -->|"Queue Full (AbortPolicy)"| Rej["Isolate Item as FAILURE (TASK_REJECTED)"]
    Pool -->|"Workers Evaluate Independently"| Collect["Collect Futures Strictly in Input Index Order"]
    Seq --> Merge["Merge Pre-Validation Failures + Pricing Results"]
    Rej --> Merge
    Collect --> Merge
    Merge --> WriteTx["Optional Short Atomic Write Tx: Persist BatchRun + ValuationRecords"]
```

- Default bounds (`BatchProcessingConfig`): `maxBatchSize = 10,000` (cap `100,000`), `queueCapacity = 10,000` (cap `200,000`), `concurrency = availableProcessors()` (cap `256`).
- Batch database lookups/writes execute outside the parallel pricing phase so HikariCP connections are never held open during CPU work.
- `lifecycleLock` (`ReentrantReadWriteLock`) prevents shutdown races, and `close()` cancels drained futures on timeout/interrupt so callers do not hang.

---

## 6. REST API Endpoint Reference

| Method | Path | Description | Status Codes |
|---|---|---|---|
| `GET` | `/api/v1/health`, `/api/health` | Service health check (`{"status":"UP","application":"bond-pricing-engine"}`) | `200` |
| `POST` | `/api/v1/bonds` | Create catalog bond (`CreateBondRequest` -> `BondResponse` + `Location`) | `201`, `400`, `409` |
| `GET` | `/api/v1/bonds/{bondId}` | Retrieve bond details (`BondResponse`) | `200`, `400`, `404` |
| `GET` | `/api/v1/bonds` | Paginated bond search (`currency`, `issuer`, `page >= 0`, `size 1..100`) | `200`, `400` |
| `PUT` | `/api/v1/bonds/{bondId}` | Update bond attributes and terms (`UpdateBondRequest`) | `200`, `400`, `404` |
| `POST` | `/api/v1/market-data/import` | Import CSV snapshot (`application/json` or `multipart/form-data` `file`) | `201`, `400`, `409`, `415` |
| `GET` | `/api/v1/market-data/snapshots` | List snapshots newest-first (`page >= 0`, `size 1..100`) | `200`, `400` |
| `GET` | `/api/v1/market-data/snapshots/{snapshotId}` | Retrieve snapshot metadata and ordered observations | `200`, `400`, `404` |
| `POST` | `/api/v1/pricing/valuate` | Single bond valuation + trace (`persistRecord` optional) | `200`, `400`, `404` |
| `POST` | `/api/v1/analytics/sensitivity` | Analytical duration, modified duration, DV01, convexity | `200`, `400`, `404` |
| `POST` | `/api/v1/analytics/elasticity` | Demand estimate via explicit `proposedPrice` or `valuationRequest` | `200`, `400`, `404` |
| `POST` | `/api/v1/batches` | Sequential/parallel batch valuation (`persistResults` optional) | `200`, `400` |

> **Conventions:** All coupon rates (`couponRate`) and yields (`marketYield`, `yield`) use **decimal fractions** (e.g., `0.06` = `6%`). Errors return sanitized `ApiErrorResponse` payloads with `fieldErrors` (including CSV `row[n].field` keys) without stack traces or SQL leaks.

---

## 7. PostgreSQL & Flyway Integration

Flyway migration [`V1__initial_schema.sql`](backend/src/main/resources/db/migration/V1__initial_schema.sql) manages 7 tables alongside `flyway_schema_history`:

- `bonds` (`NUMERIC(38,12)` face value, `NUMERIC(20,12)` coupon rate, enum `CHECK` constraints)
- `market_data_snapshots` (unique `content_hash`) & `market_observations` (`NUMERIC(24,16)` signed yield, unique `(snapshot_id, observation_id)`)
- `yield_curves` & `yield_curve_points` (`NUMERIC(24,16)` yield)
- `batch_runs` & `valuation_records` (partial unique indexes `(batch_id, correlation_id)` and `(batch_id, item_index)` where `batch_id IS NOT NULL`)

Hibernate uses `spring.jpa.hibernate.ddl-auto: validate` with `open-in-view: false` and `UTC` JDBC time zone. Automated unit/integration tests run on an isolated H2 `test` profile (`application-test.yml`), while live PostgreSQL persistence is verified against PostgreSQL 17. See [PostgreSQL & Flyway Guide](docs/postgresql-and-migrations.md).

---

## 8. Frontend Features (`frontend/src`)

- **Dashboard (`#/dashboard`):** Live backend health badge, live persisted catalog bond & snapshot counts, recent snapshots table, live session execution log, and quick navigation.
- **Bond Catalog (`#/bonds`):** Paginated bond table with ISO currency/issuer filters, detail inspector, create form, and confirmation-guarded updates.
- **Market Data (`#/market-data`):** Multipart CSV file upload and raw JSON CSV import, SHA-256 snapshot browser, observation inspector, and per-row backend validation error rendering (`row[n].field`).
- **Bond Valuation (`#/pricing`):** Direct yield or snapshot quote selector, distinct Clean Price, Accrued Interest, and Dirty Price cards, scrollable SVG cash-flow PV chart, and full trace table.
- **Yield Sensitivity (`#/sensitivity`):** Macaulay duration, modified duration, currency-scaled DV01, convexity, and metric comparison chart.
- **Price Elasticity (`#/elasticity`):** Explicit proposed price or valuation-driven dirty price modes, demand quantity/percentage deltas, and regime legend (`ELASTIC` / `UNIT_ELASTIC` / `INELASTIC`).
- **Batch Valuation (`#/batches`):** Multi-item `PARALLEL`/`SEQUENTIAL` builder preserving input order with isolated `SUCCESS`/`FAILURE` diagnostics and trace inspection.

---

## 9. Docker Architecture & One-Command Execution

[`compose.yaml`](compose.yaml) orchestrates three services on private bridge network `bondx_net`:

- **`postgres` (`postgres:17-alpine`):** Persists `/var/lib/postgresql/data` in named volume `bondx_postgres_data`; binds host port `${POSTGRES_HOST_PORT:-5433}:5432` to avoid conflicting with local PostgreSQL on `5432`; runs `pg_isready` health check.
- **`backend` (`backend/Dockerfile`):** Multi-stage Java 21 Alpine build running as non-root user `bondx`; waits for `postgres` health; connects internally to `jdbc:postgresql://postgres:5432/${POSTGRES_DB:-bondx_db}`; checks `/api/v1/health`.
- **`frontend` (`frontend/Dockerfile` + `frontend/nginx.conf`):** Multi-stage Node 24 Alpine build (`VITE_API_BASE_URL=/`) served by Nginx `1.27-alpine` on host port `${FRONTEND_PORT:-3000}:80`; waits for `backend` health; provides SPA fallback (`try_files`) and `/api/` reverse proxy configured with Docker's embedded DNS resolver (`resolver 127.0.0.11 valid=5s ipv6=off;`, caching lookups for 5 seconds) and a variable upstream (`set $backend_upstream http://backend:8080; proxy_pass $backend_upstream;`). Backend restart and container recreation scenarios were tested successfully.

### Prerequisites & Environment Setup

- **For Docker execution:** Docker Engine & Docker Compose v2.
- **For bare-metal execution:** Java JDK 21, PostgreSQL 17, Node.js LTS & npm (`backend/mvnw.cmd` or `./mvnw` included).

Copy `.env.example` to untracked `.env` in the repository root and set a strong `POSTGRES_PASSWORD`:

```powershell
Copy-Item .env.example .env
```

Never commit `.env` or real database passwords (`.env` and `.env.*` are gitignored).

### One-Command Docker Startup & Lifecycle

```powershell
# Build images and start PostgreSQL, Backend, and Frontend:
docker compose up --build
```

Once healthy:
- **Frontend UI:** `http://localhost:3000`
- **Backend Health (via Nginx `/api/` proxy):** `http://localhost:3000/api/v1/health`
- **PostgreSQL Host Access:** `localhost:5433`

```powershell
# Stop containers without removing them:
docker compose stop

# Stop and remove containers/network while preserving persistent volume (bondx_postgres_data):
docker compose down

# WARNING — PERMANENT DATA LOSS: deletes containers AND permanently wipes bondx_postgres_data:
docker compose down -v
```

### Bare-Metal Local Startup

```powershell
# Backend (PowerShell)
$env:BONDX_DB_URL = "jdbc:postgresql://localhost:5432/bondx_db"
$env:BONDX_DB_USERNAME = "postgres"
$env:BONDX_DB_PASSWORD = "<your-local-postgres-password>"
cd backend
.\mvnw.cmd spring-boot:run

# Frontend (separate terminal)
cd frontend
Copy-Item .env.example .env
npm install
npm run dev
```

Frontend dev runs at `http://localhost:5173`; backend API runs at `http://localhost:8080`.

---

## 10. Testing Instructions

```powershell
# Backend full verification & package build (168 tests on isolated H2 test profile)
cd backend
.\mvnw.cmd clean package

# Live PostgreSQL schema validation integration test (requires BONDX_DB_PASSWORD)
.\mvnw.cmd test -Dtest=PostgresPersistenceIT

# Frontend unit/component tests, TypeScript check, and Vite build (17 tests)
cd frontend
npm test
npm run typecheck
npm run build
```

Verified baseline verification counts:
- **Backend:** `168` tests passed with `0` failures, `0` errors, and `0` skipped tests (`.\mvnw.cmd clean package`, including independent 60-digit verification `BondPricingIndependentVerificationTest`, yield sensitivity, price elasticity, batch engine safety, REST controllers, and Phase 13.3 reliability/determinism suite). The complete Maven `clean package` duration was `48.631 s` (not an independently measured test-suite duration).
- **Frontend:** `17` tests passed (`Test Files: 3 passed (3)`), `tsc --noEmit` reported `0` errors, and `vite build` reported `0` errors; combined frontend checks (`npm test`, `npm run typecheck`, `npm run build`) took `12.680 s`.

---

## 11. Benchmark Methodology & Results

### Phase 13.3 Batch Stress Measurements

Measured via `Phase13BatchStressRunner` on **JDK `21.0.12`**, **Windows 11 (`amd64`)**, **`12` logical CPUs**, **`concurrency = 12`**, `queueCapacity = 25,000`, after `3` warmup runs on mixed 2–10 year multi-convention schedules (`ANNUAL`, `SEMIANNUAL`, `QUARTERLY`, `MONTHLY`):

> **Amortized Time vs. Individual Latency:** `Amortized Time / Valuation` is `Total Batch Time / Batch Size` (throughput amortization). It is **not** individual bond request latency.

| Batch Size | Mode | Total Batch Time (ms) | Throughput (val/s) | Amortized Time / Valuation (us) | Speedup vs Seq | Success / Fail / Rejected | Heap Delta (MB) |
|---:|---|---:|---:|---:|---:|---|---:|
| `10` | `SEQUENTIAL` | `44.93` | `222.56` | `4,493.12` | `1.00x` | `10 / 0 / 0` | `28.00` |
| `10` | `PARALLEL` | `34.22` | `292.22` | `3,422.06` | `1.31x` | `10 / 0 / 0` | `13.42` |
| `250` | `SEQUENTIAL` | `641.01` | `390.01` | `2,564.05` | `1.00x` | `250 / 0 / 0` | `67.34` |
| `250` | `PARALLEL` | `174.89` | `1,429.47` | `699.56` | `3.67x` | `250 / 0 / 0` | `153.98` |
| `2,000` | `SEQUENTIAL` | `4,491.66` | `445.27` | `2,245.83` | `1.00x` | `2,000 / 0 / 0` | `195.17` |
| `2,000` | `PARALLEL` | `1,633.71` | `1,224.21` | `816.85` | `2.75x` | `2,000 / 0 / 0` | `488.28` |
| `10,000` | `SEQUENTIAL` | `17,987.17` | `555.95` | `1,798.72` | `1.00x` | `10,000 / 0 / 0` | `416.82` |
| `10,000` | `PARALLEL` | `6,822.83` | `1,465.67` | `682.28` | `2.64x` | `10,000 / 0 / 0` | `458.96` |
| `25,000` | `SEQUENTIAL` | `46,673.02` | `535.64` | `1,866.92` | `1.00x` | `25,000 / 0 / 0` | `455.54` |
| `25,000` | `PARALLEL` | `19,768.23` | `1,264.66` | `790.73` | `2.36x` | `25,000 / 0 / 0` | `1,243.66` |

- **Live Docker End-to-End Sample Workflow (`http://localhost:3000/api/v1/*` -> Nginx -> Spring Boot -> PostgreSQL 17):** Executed bond creation + CSV import + persisted valuation + sensitivity + elasticity + persisted 50-item batch in **`1.284 s`** (`1,284 ms`).
- **Prebuilt-Image Cold Container Startup (`docker compose up -d --wait`):** **`22.925 s`** until all three containers reported `healthy`.
- **Note:** Cold Docker Hub base-image pulls and cold Maven/npm dependency downloads were not measured from an empty network cache. Reproducible JMH harness methodology (`BatchPricingBenchmark`, 2 forks) is documented in [docs/batch-processing-and-performance.md](docs/batch-processing-and-performance.md).

---

## 12. Known Limitations & Deferred Scope

- **Irregular coupon stubs unsupported:** Schedules require integer multiples of the coupon period between `issueDate` and `maturityDate`; non-aligned stubs fail validation cleanly.
- **Business-day adjustment deferred:** Holiday calendars and rolling conventions (`Following`, `Modified Following`) are not implemented; scheduled dates are calendar dates.
- **30/360 US non-EOM variants:** `THIRTY_360_US` applies the February end-of-month rule unconditionally; non-EOM ISDA 30/360 Bond Basis and `ACT/ACT ICMA` are not modeled separately.
- **Frontend selector & batch UI limits:** Valuation/analytics dropdowns load the first `100` bonds/snapshots (`size=100`); `BatchPage` supports direct yield input per item rather than inline snapshot quote selection.
- **Deferred audit retrieval endpoints:** Persisted valuation history listing (`GET /api/v1/valuations`), paginated snapshot observation endpoints, and batch-by-ID retrieval (`GET /api/v1/batches/{batchId}`) are deferred; the Dashboard logs live session runs alongside PostgreSQL bond/snapshot totals.
- **Verification caveats:** Cold image-pull / dependency-download timing and automated headless browser-click UI testing against Docker were not performed (`PostgresPersistenceIT` requires `BONDX_DB_PASSWORD` to run against bare-metal `localhost:5432`).
