# BondX Day-Count Convention Engine (Phase 4)

This document specifies the mathematical definitions, implementation details, precision policy, and limitations of BondX's day-count engine under `com.bondx.engine.daycount`.

---

## 1. Architecture & Interval Convention

- **Interface:** `DayCountCalculator` exposes `convention()` and `yearFraction(LocalDate startDate, LocalDate endDate)`.
- **Factory:** `DayCountCalculatorFactory` maps each existing `com.bondx.model.common.DayCountConvention` enum value (`ACT_360`, `ACT_365_FIXED`, `ACT_ACT_ISDA`, `THIRTY_360_US`) to its calculator implementation via an immutable `EnumMap`.
- **Interval Semantics:** All conventions operate on the half-open calendar interval `[startDate, endDate)`.
- **Validation:** Null `startDate`, null `endDate`, reversed dates (`endDate < startDate`), and null/unsupported conventions throw `DomainValidationException`. Same-day intervals (`startDate.equals(endDate)`) return `0` at output scale.

---

## 2. Precision and Rounding Policy

Defined in `DayCountPrecision`:

- **Arithmetic Type:** `java.math.BigDecimal` exclusively (`double` and `float` are never used).
- **Internal Calculation Precision:** `MathContext.DECIMAL128` (**34** significant decimal digits, `RoundingMode.HALF_EVEN`) for multi-segment intermediate divisions and summations (such as `ACT/ACT ISDA`), avoiding early rounding drift.
- **Output Scale:** **16** decimal places (`OUTPUT_SCALE = 16`).
- **Rounding Mode:** `RoundingMode.HALF_EVEN` (banker's rounding), applied once at the final output boundary.

---

## 3. Convention Definitions

### A. `ACT_360` (`Actual360Calculator`)
- **Formula:**
  $$\text{YearFraction} = \frac{\text{Actual Calendar Days}}{360}$$
- **Leap-Year Behavior:** Actual calendar days include February 29 when spanned, while the denominator remains fixed at `360`.

### B. `ACT_365_FIXED` (`Actual365FixedCalculator`)
- **Formula:**
  $$\text{YearFraction} = \frac{\text{Actual Calendar Days}}{365}$$
- **Leap-Year Behavior:** Actual calendar days include February 29 when spanned, while the denominator is always `365` (including periods entirely within a leap year).

### C. `ACT_ACT_ISDA` (`ActualActualIsdaCalculator`)
- **Formula:** Split `[startDate, endDate)` at January 1 calendar-year boundaries:
  $$\text{YearFraction} = \sum_{y = \text{year}(startDate)}^{\text{year}(endDate)} \frac{\text{Actual Days in Year } y}{\text{Days in Year } y}$$
  where $\text{Days in Year } y = 366$ if $y$ is a leap year (`Year.isLeap(y)`), and $365$ otherwise.
- **Implementation Approach:** Each segment's fraction is computed with 34-digit `DECIMAL128` precision and accumulated before rounding the final total once to 16 decimal places (`HALF_EVEN`).

### D. `THIRTY_360_US` (`Thirty360UsCalculator`)
- **Variant Implemented:** **US 30/360 (30U/360 with unconditional SIA/Bloomberg End-of-Month February adjustment)** — distinct from European `30E/360`.
- **EOM Assumption:** This implementation applies the February end-of-month rules **unconditionally** (assuming an EOM-adjusted US 30/360 security). Non-EOM US 30/360 (ISDA 30/360 Bond Basis where February dates are left unadjusted) is **not** separately supported under `THIRTY_360_US`.
- **Day-Adjustment Rules** for `startDate = (y1, m1, d1)` and `endDate = (y2, m2, d2)`:
  1. If both `startDate` and `endDate` are the last day of February (`28` in ordinary years, `29` in leap years), set `d2 = 30`.
  2. If `startDate` is the last day of February, set `d1 = 30`.
  3. If `d2 == 31` and (`d1 == 30` or `d1 == 31`), set `d2 = 30`.
  4. If `d1 == 31`, set `d1 = 30`.
- **Formula:**
  $$\text{YearFraction} = \frac{360(y_2 - y_1) + 30(m_2 - m_1) + (d_2 - d_1)}{360}$$
- **Key Distinction from European `30E/360`:** When `startDate` is mid-month (e.g., `2025-01-15`, `d1 = 15`) and `endDate` is `2025-03-31` (`d2 = 31`), `30/360 US` keeps `d2 = 31` (`76/360`), whereas `30E/360` would unconditionally clamp `d2` to `30` (`75/360`). Also, in a leap year such as `2024`, `2024-02-28` is not the last day of February and is therefore not adjusted to `30`, whereas `2024-02-29` is adjusted.

---

## 4. Supported and Unsupported Cases

- **Supported:**
  - All 4 conventions in `DayCountConvention`: `ACT_360`, `ACT_365_FIXED`, `ACT_ACT_ISDA`, `THIRTY_360_US` (unconditional February EOM variant).
  - Same-day, intra-year, leap-year, February month-end, December-to-January boundary, and multi-year spans.
- **Unsupported / Deferred:**
  - Non-EOM US 30/360 (ISDA Bond Basis without February EOM adjustment) is not separately modeled or implemented.
  - `ACT/ACT ICMA` (Bond Basis requiring coupon schedule frequency and quasi-coupon period dates) is not part of `DayCountConvention` in Phase 4.
  - Business-day conventions and holiday calendars (`Following`, `Modified Following`) are not implemented yet.
  - Coupon cash-flow schedule generation and pricing calculations are deferred to subsequent phases.
