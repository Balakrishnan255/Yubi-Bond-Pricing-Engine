# BondX Market Data Module (Phase 3)

This document specifies the Phase 3 CSV ingestion, validation, immutable snapshot lifecycle, and `YieldCurve` integration for **BondX**.

---

## 1. CSV Schema

BondX imports UTF-8 comma-separated files with a required header row. Lines that are blank or start with `#` are skipped while retaining physical 1-based line numbers for accurate error reporting.

### Standard Header

```csv
observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
```

| Column | Required | Format / Rule | Maps To |
| :--- | :---: | :--- | :--- |
| `observation_id` | Yes | Non-blank unique identifier per observation | `MarketData.observationId` |
| `observation_date` | Yes | Strict ISO-8601 `yyyy-MM-dd` | `MarketData.observationDate` |
| `instrument_id` | Yes | Non-blank instrument / bond reference | `MarketData.instrumentReference` |
| `currency` | Yes | 3-letter uppercase ISO-4217 code (e.g. `USD`, `EUR`) | `MarketData.currency` |
| `maturity_date` | Conditional* | Strict ISO-8601 `yyyy-MM-dd`, strictly after `observation_date` | `MarketObservation.maturityDate` |
| `tenor` | Conditional* | `<positive integer><D\|W\|M\|Y>` (e.g. `6M`, `2Y`) | `MarketObservation.tenor` |
| `yield` | Yes | Exact decimal string parsed into `BigDecimal` (negative allowed) | `MarketData.yield` |

\*At least one of `maturity_date` or `tenor` must appear in the CSV header. When `tenor` is supplied without `maturity_date`, `maturityDate` is derived relative to `observation_date`. When both are supplied on a row, they must agree.

---

## 2. Validation Rules

Validation is split between `CsvMarketDataParser` (structure/header) and `MarketDataImportValidator` (row semantics & domain construction):

1. Required base columns (`observation_id`, `observation_date`, `instrument_id`, `currency`, `yield`) and at least one maturity column (`maturity_date` or `tenor`) must exist in the header.
2. Empty files or header-only files with zero data rows are rejected.
3. Each data row must match the header column count and have no unclosed quotes.
4. `observation_date` and `maturity_date` must use strict `yyyy-MM-dd` and be valid calendar dates (for example, `2025-02-30` is rejected).
5. `currency` must be a valid 3-letter uppercase ISO-4217 code resolved via `java.util.Currency`.
6. `yield` must parse cleanly as `BigDecimal` (never `double`); negative yields (e.g. `-0.0025`) are explicitly allowed.
7. Mandatory fields (`observation_id`, `observation_date`, `instrument_id`, `currency`, `yield`) cannot be blank.
8. When `maturity_date` is supplied or derived from `tenor`, it must be strictly after `observation_date`.
9. Every validation error records the 1-based CSV physical row number, field name, and message in `MarketDataRowError`.

---

## 3. Duplicate Detection Strategy

Two uniqueness keys are enforced across every import batch:

1. **Observation ID uniqueness:** `observation_id` must be unique within the import.
2. **Market observation tuple uniqueness:** `(observation_date, instrument_id, currency, maturity_date)` must be unique within the import.

When constructing a `YieldCurve`, `YieldCurve` additionally enforces unique `maturityDate` across all points on that curve.

---

## 4. Import Failure Policy (All-or-Nothing)

BondX uses an **all-or-nothing** import policy:

- No invalid row is ever silently discarded.
- `MarketDataImportValidator` scans the entire input and accumulates all `MarketDataRowError` failures with their 1-based row numbers.
- If one or more errors occur, `MarketDataImportException` is thrown and **no `MarketDataSnapshot` is created or stored**.

---

## 5. Snapshot Lifecycle & Reproducibility

`MarketDataSnapshot` is an immutable record created by `MarketDataSnapshotFactory` and managed by `MarketDataService`:

1. **Parse & Validate:** `CsvMarketDataParser` + `MarketDataImportValidator` produce an immutable `List<MarketObservation>`.
2. **Create Snapshot:** `MarketDataSnapshotFactory` assigns:
   - `snapshotId`: unique UUID per import event (for future `ValuationRequest` references).
   - `createdAt`: UTC `Instant` when the snapshot was created (distinct from market `observationDates`).
   - `sourceFile`: source identifier.
   - `observationDates`: unmodifiable sorted `SortedSet<LocalDate>`.
   - `observations`: unmodifiable `List<MarketObservation>` preserving the imported observations.
   - `observationCount`: verified equal to `observations.size()`.
   - `contentHash`: 64-character SHA-256 hex digest computed over **canonically sorted** observation records (sorted by `observationDate`, `currency`, `instrumentReference`, `maturityDate`, `tenor`, numeric `yield`, and `observationId`) with `BigDecimal.stripTrailingZeros()` normalization. Identical observations in different CSV row orders, CRLF/LF line endings, or trailing decimal zero differences produce the exact same `contentHash`.
3. **Thread-Safe Store & Query:** `MarketDataService` synchronizes access to its internal snapshot map (`LinkedHashMap`) so concurrent imports, lookups (`findSnapshot`, `getSnapshot`), and defensive immutable snapshot listings (`listSnapshots`) never expose mutable internal state.
4. **Strict Curve Assembly:** `YieldCurveBuilder` verifies that every observation in the input set matches the target `curveDate` and `currency` and provides a `maturityDate`—rejecting mixed dates, mixed currencies, or missing maturities with `DomainValidationException` rather than silently discarding incompatible observations. `YieldCurve` preserves `CompoundingConvention` and `InterpolationMethod` without performing interpolation or inventing missing points.

---

## 6. Limitations of the Initial CSV Implementation

- **In-memory storage only:** Snapshots are stored in memory inside `MarketDataService` until PostgreSQL persistence is added in Phase 11.
- **No REST API endpoints:** No HTTP upload/query endpoints exist in Phase 3.
- **No curve interpolation calculations:** `YieldCurve` stores `InterpolationMethod`, but yield interpolation is deferred to a later engine phase.
- **No live market feeds or multi-file reconciliation:** Only local CSV streams/files are supported in Phase 3; included test CSV files contain synthetic test data only.
