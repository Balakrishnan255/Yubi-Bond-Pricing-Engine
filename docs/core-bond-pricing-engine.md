# BondX Core Bond Pricing Engine (Phase 6)

This document describes the pure Java deterministic core bond pricing engine under `com.bondx.engine.pricing`.

---

## 1. Architecture

- **`BondPricingEngine`**: Orchestrates validation, Phase 5 `CashFlowScheduleGenerator`, `PresentValueCalculator`, `AccruedInterestCalculator`, unrounded identity checks, monetary rounding at the `PricingResult` boundary, and immutable `BondValuationResult` / `PricingTrace` construction.
- **`DiscountFactorCalculator`**: Arbitrary-precision discount factor engine supporting every `CompoundingConvention`.
- **`PresentValueCalculator`**: Discounts eligible future cash flows independently and accumulates unrounded present values alongside `PricingTraceEntry` records.
- **`AccruedInterestCalculator`**: Identifies the active coupon accrual period and computes accrued interest via `DayCountCalculatorFactory` using `BondTerms.dayCountConvention()`.
- **`PricingPrecision`**: Defines internal 40-digit precision (`MathContext(40, RoundingMode.HALF_EVEN)`) and final currency monetary rounding.
- **`PricingTrace` / `PricingTraceEntry` / `BondValuationResult`**: Immutable valuation audit structures composing Phase 2 `PricingResult`.

All pricing engine classes are pure Java with zero Spring, JPA, REST, or frontend dependencies.

---

## 2. Supported Compounding Conventions & Discount Factor Formulas

Supports all five constants in `com.bondx.model.common.CompoundingConvention`:

| Convention | Periods / Year ($m$) | Formula ($t$ in years from `valuationDate` to `paymentDate`) |
| :--- | :---: | :--- |
| `ANNUAL` | 1 | $DF = \frac{1}{(1 + y)^t}$ |
| `SEMIANNUAL` | 2 | $DF = \frac{1}{(1 + y/2)^{2t}}$ |
| `QUARTERLY` | 4 | $DF = \frac{1}{(1 + y/4)^{4t}}$ |
| `MONTHLY` | 12 | $DF = \frac{1}{(1 + y/12)^{12t}}$ |
| `CONTINUOUS` | — | $DF = \exp(-y \cdot t)$ |

Year fraction $t$ is computed using `ValuationRequest.dayCountConvention()` via `DayCountCalculatorFactory`.

### Distinct Day-Count Responsibilities (`BondTerms` vs. `ValuationRequest`)

BondX intentionally keeps two separate day-count fields:
- **`BondTerms.dayCountConvention()` (Contractual Accrual Basis):** Governs contractual coupon cash-flow amounts (`RegularCashFlowScheduleGenerator`) and `AccruedInterestCalculator`.
- **`ValuationRequest.dayCountConvention()` (Market Discounting Basis):** Governs discount-time measurement $t$ from `valuationDate` to each future `paymentDate` (`PresentValueCalculator`).

This separation allows a bond with one contractual accrual convention (e.g., `THIRTY_360_US`) to be discounted using an independent market yield convention (e.g., `ACT_365_FIXED` or `ACT_ACT_ISDA`).

---

## 3. Arbitrary-Precision Fractional Power Dependency

Java `BigDecimal` does not natively support fractional exponents or $\exp(x)$. To avoid `double`, `float`, or `Math.pow`:

- **Library:** `ch.obermuhlner:big-math` pinned at **`2.3.2`** in `backend/pom.xml` (`<big-math.version>2.3.2</big-math.version>`).
- **Rationale:** Pure Java, zero transitive dependencies, MIT-licensed, and implements arbitrary-precision `BigDecimalMath.pow(base, exponent, MathContext)` and `BigDecimalMath.exp(exponent, MathContext)` deterministically.

---

## 4. Negative Yield Handling & Validation

Negative market yields are permitted in real fixed-income markets and supported by BondX:
- For periodic compounding ($m \in \{1, 2, 4, 12\}$), the base $b = 1 + \frac{y}{m}$ must satisfy $b > 0$ (equivalently $y > -m$). Yields at or below $-m$ (such as $y = -1.0$ for `ANNUAL` or $y = -2.0$ for `SEMIANNUAL`) are rejected with `DomainValidationException`.
- For `CONTINUOUS` compounding, $\exp(-y \cdot t) > 0$ for all finite real inputs within numeric bounds.

---

## 5. Present Value, Dirty Price, Accrued Interest, and Clean Price

1. **Present Value:** For each future cash flow (`paymentDate > valuationDate`),
   $$\text{PV}_i = \text{TotalCashFlow}_i \times DF_i$$
   computed at 40-digit internal precision.
2. **Dirty Price:**
   $$\text{DirtyPrice}_{\text{raw}} = \sum_{i : \text{paymentDate}_i > \text{valuationDate}} \text{PV}_i$$
3. **Accrued Interest:** For the active coupon period `[accrualStartDate, accrualEndDate)` containing `valuationDate`,
   $$\text{AccruedInterest}_{\text{raw}} = \text{FaceValue} \times \text{CouponRate} \times \text{YearFraction}(\text{accrualStartDate}, \text{valuationDate})$$
   using the bond's contractual `BondTerms.dayCountConvention()`.
4. **Clean Price:**
   $$\text{CleanPrice}_{\text{raw}} = \text{DirtyPrice}_{\text{raw}} - \text{AccruedInterest}_{\text{raw}}$$

---

## 6. Valuation-Date & Payment-Date Policy

- Valuation dates before `bond.issueDate()` or after `bond.maturityDate()` are rejected with `DomainValidationException`.
- Cash flows with `paymentDate <= valuationDate` are excluded as already paid.
- **On an intermediate coupon payment date:** The settled coupon on `valuationDate` is excluded from future cash flows, and accrued interest for the newly started period is `0` (`cleanPrice == dirtyPrice`).
- **On `maturityDate` (Post-Payment Valuation Convention):** Valuation on `maturityDate` follows the **post-payment valuation convention**, where all scheduled coupons and principal repayment due on `maturityDate` are treated as already settled/paid (`futureCashFlowCount == 0`, `dirtyPrice = 0`, `accruedInterest = 0`, `cleanPrice = 0`).
- Settlement lags (`T+1`/`T+2`) and ex-coupon periods are not modeled in the current domain and are not fabricated.

---

## 7. Precision & Monetary Rounding Policy

- **Internal Precision:** `MathContext(40, RoundingMode.HALF_EVEN)` (34 `DECIMAL128` digits + 6 guard digits). No monetary rounding occurs on intermediate discount factors, trace present values, or unrounded totals.
- **Final Monetary Boundary:** Rounded once when populating `PricingResult` using `bond.currency().getDefaultFractionDigits()` and `RoundingMode.HALF_EVEN`.
- **Rounding Identity Invariant:**
  - **Exact Unrounded Identity (Trace):** $\text{trace.unroundedDirtyPrice} = \sum \text{entry.presentValue}$ and $\text{trace.unroundedDirtyPrice} - \text{trace.unroundedAccruedInterest} = \text{trace.unroundedCleanPrice}$ hold exactly at 40-digit internal precision.
  - **Rounded Output Tolerance (`PricingResult`):** Because `dirtyPrice`, `accruedInterest`, and `cleanPrice` are each independently rounded to `currencyScale` (`HALF_EVEN`) from their unrounded trace subtotals, minor-unit rounding differences of up to 1 ulp ($|\text{clean} + \text{accrued} - \text{dirty}| \le 10^{-\text{currencyScale}}$, e.g., `$0.01` for `USD`) can occur when two sub-cent fractional tails round in opposite directions. Both `PricingResult.dirtyPrice() >= PricingResult.cleanPrice()` and the 1-ulp bound are preserved.

---

## 8. Pricing Trace Structure

`BondValuationResult` pairs the rounded `PricingResult` with an immutable `PricingTrace`:
- `PricingTrace`: `bondId`, `valuationDate`, `marketYield`, `currency`, `discountDayCountConvention`, `compoundingConvention`, immutable `List<PricingTraceEntry>`, `unroundedDirtyPrice`, `unroundedAccruedInterest`, `unroundedCleanPrice`.
- `PricingTraceEntry`: `accrualStartDate`, `accrualEndDate`, `paymentDate`, `couponAmount`, `principalAmount`, `totalCashFlow`, `yearFraction`, `discountFactor`, `presentValue`.

---

## 9. Worked Example

**Inputs:**
- `Bond`: `USD`, `faceValue = 1000`, `issueDate = 2025-01-15`, `maturityDate = 2026-01-15`
- `BondTerms`: `couponRate = 0.06` (`6%`), `ANNUAL`, `REGULAR`, `THIRTY_360_US`
- `ValuationRequest`: `valuationDate = 2025-07-15`, `marketYield = 0.06`, `THIRTY_360_US`, `ANNUAL`

**Calculation:**
1. Schedule has 1 cash flow on `2026-01-15`: `coupon = 60.00`, `principal = 1000.00`, `totalCashFlow = 1060.00`.
2. Time to payment: `yearFraction(2025-07-15, 2026-01-15) = 180 / 360 = 0.5`.
3. Discount factor: $(1 + 0.06)^{-0.5} \approx 0.9712858623572641\dots$
4. Unrounded dirty price: $1060 \times 0.9712858623572641\dots = 1029.5630140987000\dots$ -> **`1029.56`**.
5. Accrued interest: $1000 \times 0.06 \times 0.5 = 30.00$ -> **`30.00`**.
6. Clean price: $1029.5630140987000\dots - 30.00 = 999.5630140987000\dots$ -> **`999.56`**.

---

## 10. Scope Boundaries (Supported vs. Deferred)

- **Supported:** Direct yield pricing (`ValuationRequest.marketYield`) and `MarketData` observation pricing for fixed-rate bullet bonds across all `CouponFrequency`, `DayCountConvention`, and `CompoundingConvention` enums.
- **Deferred to Later Phases:** Yield-to-maturity (YTM) root finding, curve interpolation, duration/convexity, price elasticity, batch portfolio pricing, independent verification benchmarks, PostgreSQL persistence, REST APIs, and React UI.
