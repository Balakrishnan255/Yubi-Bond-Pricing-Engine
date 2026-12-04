# BondX Financial Domain Model

This document describes the Phase 2 domain model for **BondX**, located under `com.bondx.model` and guarded by pure Java invariants in `com.bondx.validation`.

---

## 1. Package Organization

```text
com.bondx.model
├── common/   # Controlled financial conventions (enums)
├── bond/     # Bond instrument, terms, cash flows, and valuation output models
└── market/   # Market yield observations, yield curves, and valuation requests

com.bondx.validation
├── DomainValidationException.java
└── DomainInvariants.java
```

---

## 2. Domain Entities & Responsibilities

### Common Conventions (`com.bondx.model.common`)

- **`CouponFrequency`** (`ANNUAL(1)`, `SEMIANNUAL(2)`, `QUARTERLY(4)`, `MONTHLY(12)`): Explicit coupon periods per year.
- **`DayCountConvention`** (`ACT_360`, `ACT_365_FIXED`, `ACT_ACT_ISDA`, `THIRTY_360_US`): Explicit accrual and year-fraction convention.
- **`CompoundingConvention`** (`ANNUAL`, `SEMIANNUAL`, `QUARTERLY`, `MONTHLY`, `CONTINUOUS`): Discounting and yield compounding basis.
- **`CouponPaymentRule`** (`REGULAR`, `END_OF_MONTH`): Controlled scheduling rule for coupon payment dates.
- **`InterpolationMethod`** (`NONE`, `LINEAR`, `LOG_LINEAR`, `CUBIC_SPLINE`): Extensibility hook for future yield-curve interpolation without implementing interpolation in Phase 2.
- **Currency**: Uses standard `java.util.Currency` (ISO-4217 codes) rather than a custom wrapper.

### Bond Models (`com.bondx.model.bond`)

- **`Bond`**: Identity and core instrument definition (`bondId`, `name`, `issuer`, `currency`, `faceValue`, `issueDate`, `maturityDate`). Does not duplicate rate/convention fields from `BondTerms`.
- **`CouponConfiguration`**: Coupon rate (`BigDecimal` decimal fraction, `>= 0`), `CouponFrequency`, and `CouponPaymentRule`.
- **`BondTerms`**: Contractual conventions composing `CouponConfiguration` alongside `DayCountConvention`, `CompoundingConvention`, and `paymentFrequency` (`CouponFrequency`). Delegating accessors (`couponRate()`, `couponFrequency()`, `paymentRule()`) avoid duplicating coupon fields.
- **`CashFlow`**: Scheduled contractual payment (`paymentDate`, `accrualStartDate`, `accrualEndDate`, `couponAmount`, `principalAmount`, `totalPaymentAmount`).
- **`PricingResult`**: Immutable valuation output (`bondId`, `valuationDate`, `cleanPrice`, `dirtyPrice`, `accruedInterest`, `currency`) populated in later calculation phases.

### Market & Request Models (`com.bondx.model.market`)

- **`MarketData`**: Market yield observation (`observationId`, `observationDate`, `yield`, `currency`, optional `instrumentReference`). Negative yields are permitted.
- **`YieldCurvePoint`**: Individual `(maturityDate, yield)` observation on a curve. Negative yields are permitted.
- **`YieldCurve`**: Immutable term structure (`curveId`, `curveDate`, `currency`, `compoundingConvention`, `interpolationMethod`, chronologically sorted `points`).
- **`ValuationRequest`**: Valuation input (`bondId`, `valuationDate`, optional `marketYield`, optional `marketDataReference`, `dayCountConvention`, `compoundingConvention`). Requires at least one of `marketYield` or `marketDataReference`.

---

## 3. Model Relationships

```text
Bond ──(referenced by bondId)──▶ ValuationRequest ──▶ PricingResult
  │                                     │
  └── paired with BondTerms             └── references MarketData or YieldCurve
                    │                                       │
                    └── composes CouponConfiguration        └── contains sorted YieldCurvePoint[]
```

- `Bond` and `BondTerms` separate static instrument identity/principal/dates from contractual pricing conventions.
- `BondTerms` composes `CouponConfiguration` rather than duplicating `couponRate` and `couponFrequency`.
- `ValuationRequest` references a `Bond` (`bondId`) and supplies either an explicit `marketYield` or a `marketDataReference` (`MarketData` / `YieldCurve`) plus explicit valuation conventions.
- `CashFlow` represents individual future schedule items generated for a `Bond` + `BondTerms` in Phase 3+.
- `PricingResult` records the clean/dirty price and accrued interest produced from a `ValuationRequest` in later pricing phases.

---

## 4. Why `BigDecimal` Is Used

Binary floating-point types (`double` / `float`) cannot represent base-10 fractions such as `0.05` or `0.0025` exactly, causing cumulative rounding drift across multi-period coupon discounting, accrued interest, and sensitivity differences. `BigDecimal` guarantees exact decimal representation and explicit rounding control, and `compareTo` is used for numerical invariants so equivalent values with different scales (e.g., `25.0 + 1000.00 = 1025.000`) compare cleanly.

---

## 5. Why Domain Models Are Separated from API DTOs

- **Framework independence**: `com.bondx.model` and `com.bondx.validation` use only standard Java (`java.math.BigDecimal`, `java.time.LocalDate`, `java.util.Currency`), keeping the domain and pure-Java `com.bondx.engine` decoupled from Spring Web and Jackson serialization.
- **Schema stability**: HTTP request/response JSON shapes (`com.bondx.dto`) can evolve for UI ergonomics or versioning without breaking internal financial invariants.
- **Defense in depth**: API DTOs validate transport syntax (Bean Validation), whereas domain records enforce financial invariants at construction time regardless of caller (REST controller, batch job, or unit test).

---

## 6. Key Domain Validation Rules

Implemented via `DomainInvariants` (throwing `DomainValidationException`, pure Java):

- Mandatory identifiers (`bondId`, `name`, `issuer`, `observationId`, `curveId`) cannot be null or blank; optional references (`instrumentReference`, `marketDataReference`) cannot be blank if provided.
- `Bond.faceValue` must be strictly positive (`> 0`).
- `CouponConfiguration.couponRate` must be non-negative (`>= 0`, allowing zero-coupon bonds).
- `Bond.maturityDate` must be strictly after `Bond.issueDate`.
- Financial conventions (`CouponFrequency`, `DayCountConvention`, `CompoundingConvention`, `CouponPaymentRule`, `InterpolationMethod`) and `Currency` must be explicitly specified (non-null).
- `CashFlow` requires `accrualEndDate > accrualStartDate`, `paymentDate >= accrualEndDate`, non-negative `couponAmount`, `principalAmount`, and `totalPaymentAmount`, and `totalPaymentAmount.compareTo(couponAmount + principalAmount) == 0`.
- `PricingResult` requires non-negative `cleanPrice`, `dirtyPrice`, and `accruedInterest`, with `dirtyPrice >= cleanPrice`.
- `MarketData.yield`, `YieldCurvePoint.yield`, and `ValuationRequest.marketYield` explicitly **allow negative yields** to support negative-rate markets.
- `YieldCurve` requires a non-empty point list, every `point.maturityDate` strictly after `curveDate`, unique maturities, and stores an unmodifiable chronologically sorted copy.
- `ValuationRequest` requires at least one of `marketYield` or `marketDataReference`.
