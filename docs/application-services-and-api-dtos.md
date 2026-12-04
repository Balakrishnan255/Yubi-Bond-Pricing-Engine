# BondX Application Services & API DTO Architecture (Phase 11 – Step 4.1)

## 1. Architectural Responsibilities

The application layer (`com.bondx.application.*`) and API contract layer (`com.bondx.api.dto.*`) bridge persistence (`com.bondx.repository`, `com.bondx.persistence.mapper`) with BondX's pure Java financial engines (`com.bondx.engine.*`) while keeping controllers completely separate (Step 4.2):

- **No financial math in services or DTOs:** All pricing, accrual, schedule generation, duration/convexity/DV01, constant-elasticity demand, and bounded batch scheduling stay inside existing engine classes.
- **No JPA entities in DTOs:** Request and response DTOs are immutable Java `record`s containing strictly API-facing primitives, `BigDecimal`, Java time types, and controlled domain enums.
- **Managed Engine Beans ([`FinancialEngineConfig`](../backend/src/main/java/com/bondx/config/FinancialEngineConfig.java)):** Registers pure Java engines as Spring singletons and wires `@Bean(destroyMethod = "close")` on `BatchBondPricingEngine` (`bondx.batch.max-batch-size`, `bondx.batch.concurrency`, `bondx.batch.queue-capacity`).

---

## 2. API DTO Design & Financial Conventions (`com.bondx.api.dto.*`)

**Decimal-fraction convention:** Consistent with `com.bondx.model.*`, all coupon rates (`couponRate`) and market yields (`marketYield`, `yield`) are **decimal fractions** (for example `0.05` = `5%`, `-0.0125` = `-1.25%`). Elasticity demand percentage outputs (`priceChangePercentage`, `demandChangePercentage`, `localLinearDemandChangePercentage`) follow `ElasticityPrecision` percentage points (`1.00000000` = `+1%`).

| Package | Request DTOs | Response DTOs | Notes |
|---|---|---|---|
| `common` | — | `PagedResponse<T>` | Isolates API consumers from Spring Data `Page` internals. |
| `bond` | `CreateBondRequest`, `UpdateBondRequest`, `BondTermsRequest` | `BondResponse`, `BondSummaryResponse`, `BondTermsResponse` | Validates positive `faceValue`, ISO-4217 3-letter uppercase `currency`, non-negative `couponRate`. |
| `market` | `MarketDataImportRequest` | `MarketDataSnapshotResponse`, `MarketDataSnapshotSummaryResponse`, `MarketObservationResponse` | Decouples application service from `MultipartFile`; exposes validated quotes & SHA-256 `contentHash`. |
| `pricing` | `BondValuationRequest` | `BondValuationResponse`, `PricingTraceResponse`, `PricingTraceEntryResponse` | Accepts either direct `marketYield` or `snapshotId` + `marketDataReference`; returns currency-rounded prices + 40-digit trace subtotals. |
| `sensitivity` | `YieldSensitivityRequest` | `YieldSensitivityResponse` | Wraps `BondValuationRequest`; exposes rounded duration, modified duration, DV01, convexity, and sign convention. |
| `elasticity` | `DemandCalculationRequest` | `DemandCalculationResponse` | Accepts **either** explicit `proposedPrice > 0` **or** `valuationRequest` (dirty price via `BondValuationDemandAdapter`), plus `E < 0`. |
| `batch` | `BatchValuationRequest`, `BatchValuationItemRequest` | `BatchValuationResponse`, `BatchValuationItemResponse` | Preserves input correlation order, `BatchItemStatus`, `BatchFailureType`, and sanitized errors. |

---

## 3. Application Service Responsibilities & Integrations

1. **[`BondApplicationService`](../backend/src/main/java/com/bondx/application/bond/BondApplicationService.java):**
   - CRUD + paginated currency/issuer search against `BondEntityRepository` and `BondPersistenceMapper`.
   - Enforces domain invariants (`Bond`, `BondTerms`, `CouponConfiguration`) and checks duplicate `bondId` -> `HttpStatus.CONFLICT` (`409`).
2. **[`MarketDataApplicationService`](../backend/src/main/java/com/bondx/application/market/MarketDataApplicationService.java):**
   - Delegates CSV parsing, row-level all-or-nothing validation, and SHA-256 hashing strictly to `MarketDataService`.
   - Checks `MarketDataSnapshotEntityRepository.findByContentHash(...)` to prevent duplicate snapshots (`409 CONFLICT`), persists snapshot + observations via `MarketDataPersistenceMapper`, and resolves `MarketData` quotes cleanly for valuation services.
3. **[`PricingApplicationService`](../backend/src/main/java/com/bondx/application/pricing/PricingApplicationService.java):**
   - Resolves `(Bond, BondTerms, ValuationRequest, optional MarketData)` via shared [`ValuationDtoSupport`](../backend/src/main/java/com/bondx/application/pricing/ValuationDtoSupport.java).
   - Invokes `BondPricingEngine.price(...)`, preserves rounding/trace subtotals untouched, and persists `ValuationRecordEntity` via `ValuationPersistenceMapper` when `persistRecord == true`.
4. **[`SensitivityApplicationService`](../backend/src/main/java/com/bondx/application/sensitivity/SensitivityApplicationService.java):**
   - Resolves valuation inputs and delegates strictly to `YieldSensitivityEngine.calculate(...)`.
5. **[`ElasticityApplicationService`](../backend/src/main/java/com/bondx/application/elasticity/ElasticityApplicationService.java):**
   - Enforces mutual exclusion (`proposedPrice` XOR `valuationRequest`) and delegates to `PriceElasticityEngine` or `BondPricingEngine` + `BondValuationDemandAdapter`.
6. **[`BatchApplicationService`](../backend/src/main/java/com/bondx/application/batch/BatchApplicationService.java):**
   - Enforces `maxBatchSize`, unique `correlationId`s, and non-null items; batch-loads catalog bonds, isolates missing-bond/market-data items cleanly as `VALIDATION_ERROR`, executes resolvable items via `BatchBondPricingEngine.execute(...)`, merges exact input order, and optionally persists `BatchRunEntity` + ordered `ValuationRecordEntity` rows.

---

## 4. Transaction Boundaries

- **`@Transactional(readOnly = true)`:** Used on all lookup/list operations (`getBond`, `listBonds`, `getSnapshot`, `listSnapshots`, `resolveMarketData`, `analyzeSensitivity`, `calculateDemand`, and `BatchPersistenceSupport.loadCatalogBondsById`).
- **`@Transactional` write transactions:** Used on `createBond`, `updateBond`, `importMarketData`, `priceBond`, and `BatchPersistenceSupport.persistBatchRun`.
- **Decoupled batch execution (`BatchApplicationService` + [`BatchPersistenceSupport`](../backend/src/main/java/com/bondx/application/batch/BatchPersistenceSupport.java)):** `executeBatch(...)` is intentionally **not `@Transactional`**. Database reads run in a brief read-only tx (`loadCatalogBondsById`), parallel CPU pricing executes in-memory across `BatchBondPricingEngine` worker threads with **zero database connections held open**, and optional persistence executes afterward in a single atomic write tx (`persistBatchRun`).
- **Lazy collection safety:** `getSnapshot` explicitly loads `MarketObservationEntity` rows inside the active read-only transaction before mapping rather than leaking Hibernate proxies outside transactions.

---

## 5. Error-Handling Decisions ([`GlobalExceptionHandler`](../backend/src/main/java/com/bondx/exception/GlobalExceptionHandler.java))

| Exception | HTTP Status | Client Payload Behavior |
|---|---|---|
| `BondXException` | `ex.getStatus()` (`404`, `409`, `422`, `400`) | Clean `ApiErrorResponse` message (`bond not found`, duplicate ID, etc.). |
| `MethodArgumentNotValidException` | `400 Bad Request` | Bean validation `fieldErrors` map. |
| `DomainValidationException` | `400 Bad Request` | Pure domain violation message (e.g., invalid date range, unsupported currency). |
| `MarketDataImportException` | `400 Bad Request` | `"Market data import validation failed"` + per-row `row[n].field` entries. |
| `HttpMessageNotReadableException` | `400 Bad Request` | `"Malformed request payload"`. |
| `DataIntegrityViolationException` | `409 Conflict` | Sanitized `"Resource conflict or duplicate identifier"` (no raw SQL/constraint leaks). |
| Fallback `Exception` | `500 Internal Server Error` | Generic message; server logs retain stack trace safely. |

---

## 6. Unsupported / Deferred Capabilities (Preserved Explicitly)

1. **Ad-hoc inline bond pricing via `BondValuationRequest`:** Current `BondValuationRequest` prices persisted catalog bonds identified by `bondId` rather than accepting inline ad-hoc `Bond` definitions. Supporting transient unpersisted bonds would require an additional request subtype in a future enhancement.
2. **Schedule preview, paginated snapshot observations, batch retrieval & yield curve endpoints:** `CashFlowScheduleGenerator`, `MarketObservationEntityRepository.findBySnapshotSnapshotIdOrderByIdAsc`, `BatchRunEntityRepository`, and `YieldCurveEntityRepository` exist cleanly; because existing Step 4.1 application services intentionally do not expose dedicated `listObservations`, `getBatch`, schedule-preview, or yield-curve methods, REST endpoints `GET /api/v1/market-data/snapshots/{snapshotId}/observations` and `GET /api/v1/batches/{batchId}` are deferred rather than inventing parallel services or bypassing application services from controllers. Full observations are currently returned on `GET /api/v1/market-data/snapshots/{snapshotId}`.
3. **`updateBond` vs historical valuations:** Updating a catalog bond does not retroactively rewrite historical `valuation_records` (which retain point-in-time request inputs and rounded price outputs).

---

## 7. REST API Endpoints (`com.bondx.controller`, Phase 11 – Step 4.2)

### Endpoint Reference Table

| Controller | Method | Route | Request Representation | Response DTO | Status Codes |
|---|---|---|---|---|---|
| [`HealthController`](../backend/src/main/java/com/bondx/controller/HealthController.java) | `GET` | `/api/v1/health`, `/api/health` | — | `HealthResponse` | `200 OK` |
| [`BondController`](../backend/src/main/java/com/bondx/controller/BondController.java) | `POST` | `/api/v1/bonds` | `CreateBondRequest` | `BondResponse` (+ `Location`) | `201 Created`, `400`, `409` |
| [`BondController`](../backend/src/main/java/com/bondx/controller/BondController.java) | `GET` | `/api/v1/bonds/{bondId}` | Path `bondId` (`<= 64`) | `BondResponse` | `200 OK`, `400`, `404` |
| [`BondController`](../backend/src/main/java/com/bondx/controller/BondController.java) | `GET` | `/api/v1/bonds` | Query `currency`, `issuer`, `page` (`>= 0`), `size` (`1..100`) | `PagedResponse<BondSummaryResponse>` | `200 OK`, `400` |
| [`BondController`](../backend/src/main/java/com/bondx/controller/BondController.java) | `PUT` | `/api/v1/bonds/{bondId}` | Path `bondId`, `UpdateBondRequest` | `BondResponse` | `200 OK`, `400`, `404` |
| [`MarketDataController`](../backend/src/main/java/com/bondx/controller/MarketDataController.java) | `POST` | `/api/v1/market-data/import` | JSON `MarketDataImportRequest` **or** multipart `file` | `MarketDataSnapshotResponse` (+ `Location`) | `201 Created`, `400`, `409`, `415` |
| [`MarketDataController`](../backend/src/main/java/com/bondx/controller/MarketDataController.java) | `GET` | `/api/v1/market-data/snapshots` | Query `page` (`>= 0`), `size` (`1..100`) | `PagedResponse<MarketDataSnapshotSummaryResponse>` | `200 OK`, `400` |
| [`MarketDataController`](../backend/src/main/java/com/bondx/controller/MarketDataController.java) | `GET` | `/api/v1/market-data/snapshots/{snapshotId}` | Path `snapshotId` (`<= 128`) | `MarketDataSnapshotResponse` | `200 OK`, `400`, `404` |
| [`PricingController`](../backend/src/main/java/com/bondx/controller/PricingController.java) | `POST` | `/api/v1/pricing/valuate` | `BondValuationRequest` | `BondValuationResponse` | `200 OK`, `400`, `404` |
| [`SensitivityController`](../backend/src/main/java/com/bondx/controller/SensitivityController.java) | `POST` | `/api/v1/analytics/sensitivity` | `YieldSensitivityRequest` | `YieldSensitivityResponse` | `200 OK`, `400`, `404` |
| [`ElasticityController`](../backend/src/main/java/com/bondx/controller/ElasticityController.java) | `POST` | `/api/v1/analytics/elasticity` | `DemandCalculationRequest` | `DemandCalculationResponse` | `200 OK`, `400`, `404` |
| [`BatchController`](../backend/src/main/java/com/bondx/controller/BatchController.java) | `POST` | `/api/v1/batches` | `BatchValuationRequest` | `BatchValuationResponse` | `200 OK`, `400` |

> [!NOTE]
> Batch execution is exposed solely under `/api/v1/batches` via `BatchController` rather than duplicating `/api/v1/pricing/batch`, aligning 1:1 with `BatchApplicationService` while keeping `PricingController` focused on single-bond valuation (`PricingApplicationService`).

---

### Validation Behavior & Standardized Error Format

- **Payload validation (`@Valid`):** Jakarta Bean Validation runs on all `@RequestBody` DTOs (`MethodArgumentNotValidException` -> `400 Bad Request` with `fieldErrors`).
- **Path & query validation (`@Validated`):** Controllers enforce `@NotBlank`/`@Size` on IDs, ISO-4217 `^[A-Z]{3}$` on currency filters, `page >= 0`, and `1 <= size <= 100` (`HandlerMethodValidationException` / `ConstraintViolationException` / `MethodArgumentTypeMismatchException` -> `400 Bad Request`). Invalid page sizes (`0`, negative, `> 100`) are explicitly rejected instead of silently clamped.
- **Domain, CSV & persistence translation (`GlobalExceptionHandler`):** `DomainValidationException` (`400`), `MarketDataImportException` (`400` with `row[n].field` keys), `BondXException` (`404`/`409`/`422`), `DataIntegrityViolationException` (`409` sanitized), `NoResourceFoundException` (`404`), and unexpected errors (`500` generic message) never expose stack traces, SQL, or credentials.

Example `400 Bad Request` (`ApiErrorResponse`):

```json
{
  "timestamp": "2025-01-01T12:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Request validation failed",
  "path": "/api/v1/bonds",
  "fieldErrors": {
    "currency": "currency must be a 3-letter uppercase ISO-4217 code",
    "faceValue": "faceValue must be strictly positive"
  }
}
```

---

### Example API Requests & Responses

**1. Create Bond (`POST /api/v1/bonds` -> `201 Created`)**

```json
{
  "bondId": "BOND-5Y-BENCH",
  "name": "BondX 5Y Benchmark",
  "issuer": "BondX Treasury",
  "currency": "USD",
  "faceValue": 10000.00,
  "issueDate": "2025-01-01",
  "maturityDate": "2030-01-01",
  "terms": {
    "couponRate": 0.08,
    "couponFrequency": "ANNUAL",
    "paymentRule": "REGULAR",
    "dayCountConvention": "THIRTY_360_US",
    "compoundingConvention": "ANNUAL",
    "paymentFrequency": "ANNUAL"
  }
}
```

**2. Single Bond Valuation (`POST /api/v1/pricing/valuate` -> `200 OK`)**

Request:

```json
{
  "bondId": "BOND-5Y-BENCH",
  "valuationDate": "2025-01-01",
  "marketYield": 0.10,
  "dayCountConvention": "THIRTY_360_US",
  "compoundingConvention": "ANNUAL",
  "persistRecord": true
}
```

Response excerpt:

```json
{
  "valuationRecordId": "11111111-1111-1111-1111-111111111111",
  "bondId": "BOND-5Y-BENCH",
  "valuationDate": "2025-01-01",
  "currency": "USD",
  "cleanPrice": 9241.84,
  "dirtyPrice": 9241.84,
  "accruedInterest": 0.00,
  "marketYield": 0.10,
  "futureCashFlowCount": 5
}
```

**3. Batch Execution (`POST /api/v1/batches` -> `200 OK`)**

```json
{
  "executionMode": "PARALLEL",
  "persistResults": true,
  "items": [
    {
      "correlationId": "ITEM-1",
      "valuationRequest": {
        "bondId": "BOND-5Y-BENCH",
        "valuationDate": "2025-01-01",
        "marketYield": 0.10,
        "dayCountConvention": "THIRTY_360_US",
        "compoundingConvention": "ANNUAL",
        "persistRecord": false
      }
    }
  ]
}
```
