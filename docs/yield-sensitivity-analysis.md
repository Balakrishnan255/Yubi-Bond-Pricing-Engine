# BondX Yield Sensitivity Analysis (`com.bondx.engine.sensitivity`)

## 1. Overview & Architecture

The `com.bondx.engine.sensitivity` module computes analytical first- and second-order yield sensitivity metrics strictly from Phase 6 [`BondPricingEngine`](../backend/src/main/java/com/bondx/engine/pricing/BondPricingEngine.java) outputs without duplicating cash-flow scheduling, day-count arithmetic, or discount-factor evaluation:

- **`YieldSensitivityEngine`**: Main entry point. Accepts either `(Bond, BondTerms, ValuationRequest[, MarketData])` (delegating valuation to `BondPricingEngine`) or an already-computed `BondValuationResult`. Iterates `PricingTrace.entries()` once using full 40-digit internal values (`unroundedDirtyPrice`, `entry.yearFraction()`, `entry.presentValue()`).
- **`SensitivityPrecision`**: Defines internal arithmetic precision (`40` significant digits, `RoundingMode.HALF_EVEN` via `PricingPrecision.INTERNAL_MATH_CONTEXT`), output scale `8` for duration/convexity, basis point constant `0.0001`, currency-scale DV01 rounding via `PricingPrecision.roundMonetary(...)`, and the documented DV01 sign convention.
- **`YieldSensitivityResult`**: Immutable result record exposing rounded output metrics alongside valuation metadata (`bondId`, `valuationDate`, `currency`, `valuationYield`, `compoundingConvention`, `discountDayCountConvention`, `YieldSensitivityMetadata`).
- **`YieldSensitivityMetadata`**: Immutable audit record exposing precision configuration, DV01 sign convention, `futureCashFlowCount`, `unroundedDirtyPrice`, and full unrounded 40-digit sensitivity values.

---

## 2. Mathematical Derivations Consistent with `DiscountFactorCalculator`

Let future cash flows (`paymentDate > valuationDate`) have amounts $CF_i \ge 0$, year fractions $t_i \ge 0$ (`PricingTraceEntry.yearFraction()`), and present values $PV_i = CF_i \cdot DF_i(y)$, so that the unrounded dirty price is:

$$P(y) = \sum_{i} PV_i = \sum_{i} CF_i \cdot DF_i(y)$$

All metrics require $P(y) > 0$ and at least one future cash flow.

### 2.1 Macaulay Duration

Macaulay duration is the present-value-weighted average time (in years) to future cash flows:

$$D_{\text{mac}} = \frac{\sum_{i} t_i \cdot PV_i}{\sum_{i} PV_i} = \frac{\sum_{i} t_i \cdot PV_i}{P(y)}$$

### 2.2 Periodic Compounding (`ANNUAL` $m=1$, `SEMIANNUAL` $m=2$, `QUARTERLY` $m=4$, `MONTHLY` $m=12$)

In `DiscountFactorCalculator`, periodic discount factors are defined using annualized yield $y$ and compounding base $b = 1 + \frac{y}{m} > 0$:

$$DF_i(y) = \left(1 + \frac{y}{m}\right)^{-m t_i}$$

#### First Derivative & Modified Duration

$$\frac{\partial DF_i}{\partial y} = (-m t_i)\left(1 + \frac{y}{m}\right)^{-m t_i - 1} \cdot \frac{1}{m} = -\frac{t_i}{1 + y/m} \, DF_i(y)$$

Summing over all future cash flows:

$$\frac{dP}{dy} = -\frac{1}{1 + y/m} \sum_{i} t_i \cdot PV_i = -\frac{P(y) \cdot D_{\text{mac}}}{1 + y/m}$$

Therefore, modified duration is:

$$D_{\text{mod}} = -\frac{1}{P(y)} \frac{dP}{dy} = \frac{D_{\text{mac}}}{1 + y/m}$$

#### Second Derivative & Convexity

Differentiating $\frac{\partial DF_i}{\partial y} = -t_i \left(1 + \frac{y}{m}\right)^{-m t_i - 1}$ with respect to $y$:

$$\frac{\partial^2 DF_i}{\partial y^2} = (-t_i)(-m t_i - 1)\left(1 + \frac{y}{m}\right)^{-m t_i - 2} \cdot \frac{1}{m} = \frac{t_i (m t_i + 1)}{m \left(1 + y/m\right)^2} \, DF_i(y)$$

Dividing by $P(y)$ gives exact analytical periodic convexity (in $\text{years}^2$):

$$\text{Convexity} = \frac{1}{P(y)} \frac{d^2 P}{dy^2} = \frac{\sum_{i} t_i (m t_i + 1) \cdot PV_i}{m \cdot P(y) \cdot \left(1 + y/m\right)^2}$$

When $t_k = k / m$ aligns on exact period multiples, this reduces identically to the standard period-indexed formula $\frac{\sum k(k+1) PV_k}{m^2 P(y) (1+y/m)^2}$, while remaining exact $\frac{1}{P}\frac{d^2 P}{dy^2}$ for arbitrary day-count fractional dates $t_i$.

### 2.3 Continuous Compounding (`CONTINUOUS`)

In `DiscountFactorCalculator`, continuous discount factors are:

$$DF_i(y) = e^{-y t_i}$$

Differentiating with respect to $y$:

$$\frac{\partial DF_i}{\partial y} = -t_i e^{-y t_i} = -t_i \, DF_i(y), \qquad \frac{\partial^2 DF_i}{\partial y^2} = t_i^2 e^{-y t_i} = t_i^2 \, DF_i(y)$$

Therefore:

$$D_{\text{mod}} = -\frac{1}{P(y)} \frac{dP}{dy} = D_{\text{mac}}$$

$$\text{Convexity} = \frac{1}{P(y)} \frac{d^2 P}{dy^2} = \frac{\sum_{i} t_i^2 \cdot PV_i}{P(y)}$$

---

## 3. DV01 & Sign Conventions

DV01 (Dollar Value of a Basis Point / PVBP) measures the approximate monetary change in dirty price for a 1 basis point ($\Delta y = 0.0001$) parallel yield shift using **unrounded internal dirty price and unrounded modified duration**:

$$\text{DV01} = P_{\text{dirty, unrounded}} \cdot D_{\text{mod, unrounded}} \cdot 0.0001$$

**Sign convention (`POSITIVE_MAGNITUDE_FOR_APPROXIMATE_PRICE_DECREASE_ON_1BP_YIELD_INCREASE`):**
- $\text{DV01} \ge 0$ for standard non-negative bond cash flows.
- A positive DV01 reports the **magnitude of the approximate price drop** when yield increases by `+1 bp` (`+0.0001`), equivalently the approximate price gain when yield decreases by `-1 bp`.
- Second-order relative price approximation:

$$\frac{\Delta P}{P} \approx -D_{\text{mod}} \, \Delta y + \frac{1}{2} \, \text{Convexity} \, (\Delta y)^2$$

---

## 4. Precision, Rounding & Validation Policy

- **Internal precision:** `40` significant digits (`MathContext(40, RoundingMode.HALF_EVEN)`), reusing `PricingPrecision`. All cash-flow sums, duration divisions, convexity terms, and `unroundedDv01` keep full internal precision.
- **Output boundary rounding:**
  - `macaulayDuration` (years), `modifiedDuration` (years), and `convexity` ($\text{years}^2$) round once at the output boundary to **`8` decimal places** using `RoundingMode.HALF_EVEN`.
  - `dv01` rounds once at the output boundary to the bond currency's decimal fraction digits (`Currency.getDefaultFractionDigits()`, e.g., `2` for `USD`, `0` for `JPY`, `3` for `BHD`).
- **Validation & edge-case rejections (`DomainValidationException`):**
  - Null inputs (`valuationResult`, `bond`, `terms`, `request`, `marketData`).
  - No future cash flows (including maturity-date valuations where post-payment valuation leaves `futureCashFlowCount == 0` and `dirtyPrice == 0`).
  - Zero or non-positive unrounded dirty price.
  - Periodic compounding base $1 + y/m \le 0$.
  - Currencies without standard decimal fraction digits (e.g., `XXX`).

---

## 5. Limitations & Assumptions

1. **Parallel flat-yield assumption:** Measures sensitivity to parallel shifts of the flat valuation yield $y$ under the request's `CompoundingConvention` and discount `DayCountConvention`, assuming fixed contractual cash flows (option-free bonds; not Option-Adjusted Duration/Convexity).
2. **Post-payment maturity convention:** Inherited from Phase 6 `BondPricingEngine`; on maturity date no future flows remain (`P = 0`), so duration/convexity are rejected as mathematically undefined.
3. **Currency-scale DV01 on tiny notionals or ultra-short maturities:** For very small notionals or 1-day-to-maturity bonds in low-decimal currencies (e.g., USD or JPY), currency-rounded `dv01` may round to `0.00`/`0`; exact high-precision `unroundedDv01` remains available in `YieldSensitivityResult.metadata()`.
4. **Upstream day-count precision:** Phase 4 `DayCountCalculator` outputs `yearFraction` to `16` decimal places, matching the valuation trace input used identically by both `BondPricingEngine` and `YieldSensitivityEngine`.
