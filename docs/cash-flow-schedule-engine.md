# BondX Cash-Flow Schedule Engine (Phase 5)

This document describes the pure Java contractual cash-flow schedule generation engine under `com.bondx.engine.schedule`.

---

## 1. Architecture

- **`CashFlowScheduleGenerator`**: Pure Java interface exposing `generateSchedule(Bond bond, BondTerms terms)` returning an immutable, chronological `List<CashFlow>`.
- **`RegularCashFlowScheduleGenerator`**: Deterministic implementation coordinating date-boundary generation, day-count integration (`DayCountCalculatorFactory`), monetary coupon rounding, bullet principal repayment, and post-generation schedule invariant checks.
- **Framework Independence**: Zero Spring, JPA, REST, or frontend dependencies.

---

## 2. Coupon Frequency Handling

Supports all four values defined in `com.bondx.model.common.CouponFrequency`:

| Frequency | Periods / Year | Months / Period |
| :--- | :---: | :---: |
| `ANNUAL` | 1 | 12 |
| `SEMIANNUAL` | 2 | 6 |
| `QUARTERLY` | 4 | 3 |
| `MONTHLY` | 12 | 1 |

`terms.couponFrequency()` must equal `terms.paymentFrequency()`. Mismatched frequencies are rejected with `DomainValidationException` because no compounding/reset policy for separate payment vs accrual frequencies is defined in the current domain model.

---

## 3. Accrual Dates vs. Payment Dates

- Each period $i$ defines a half-open accrual interval `[accrualStartDate, accrualEndDate)`.
- Periods are strictly contiguous: `period[0].accrualStartDate == bond.issueDate()`, `period[i].accrualStartDate == period[i-1].accrualEndDate`, and `period[last].accrualEndDate == bond.maturityDate()`.
- **Payment Date Rule:** Without business-day rolling or holiday calendars in the current domain model, each cash flow's `paymentDate` equals its `accrualEndDate` (always `<= bond.maturityDate()`).
- **`CouponPaymentRule` Handling:**
  - `REGULAR`: Steps backward from `maturityDate` by `periodMonths` (`maturityDate.minusMonths((periodCount - i) * periodMonths)`). Requires `boundary[0].equals(issueDate)`.
  - `END_OF_MONTH`: Requires both `issueDate` and `maturityDate` to be month-end dates and places every intermediate boundary at `YearMonth.atEndOfMonth()` (handling leap day `Feb 29` and non-leap `Feb 28` automatically).

---

## 4. Coupon Calculation & Day-Count Integration

For each period `[accrualStart, accrualEnd)`:

1. Obtain the `DayCountCalculator` via `DayCountCalculatorFactory.getCalculator(terms.dayCountConvention())`.
2. Compute `yearFraction = calculator.yearFraction(accrualStart, accrualEnd)` (scale `16`, `HALF_EVEN`, computed internally at `MathContext.DECIMAL128`).
3. Compute the unrounded coupon:
   $$\text{Coupon}_{\text{raw}} = \text{FaceValue} \times \text{CouponRate} \times \text{YearFraction}$$
   where `CouponRate` is a decimal fraction (e.g., `0.08` for `8%`), multiplied using `MathContext.DECIMAL128` (34 digits) with no intermediate rounding.

---

## 5. Precision and Monetary Rounding Policy

- All arithmetic uses `java.math.BigDecimal` (`double` and `float` are prohibited).
- Rounding is applied **once** at the cash-flow monetary boundary:
  - Monetary scale: `bond.currency().getDefaultFractionDigits()` (e.g., `2` for `USD`/`EUR`, `0` for `JPY`). Pseudo-currencies without decimal fraction digits (`< 0`, such as `XXX`) are rejected with `DomainValidationException`.
  - Rounding mode: `RoundingMode.HALF_EVEN` (banker's rounding, consistent with `DayCountPrecision`).

---

## 6. Principal Repayment

- Only **bullet principal repayment at maturity** is modeled by `Bond` and `BondTerms` (amortizing or sinking-fund schedules are not represented in the domain model).
- Intermediate periods have `principalAmount = 0` (at currency scale).
- The final period at `maturityDate` has `principalAmount = faceValue` (at currency scale) and `totalPaymentAmount = couponAmount + principalAmount`.
- Post-generation validation confirms principal repayment occurs **exactly once** across the schedule.

---

## 7. Stub-Period Support, Limitations, and Unsupported Conventions

- **Irregular Stubs Rejected:** `Bond` and `BondTerms` do not currently store `firstCouponDate`, `lastCouponDate`, or stub-type (`SHORT_FRONT`, `LONG_FRONT`, `SHORT_BACK`, `LONG_BACK`). Therefore, if `(issueDate, maturityDate)` does not span a positive integer multiple of `periodMonths` (or `issueDate` fails alignment under `REGULAR` / month-end validation under `END_OF_MONTH`), `RegularCashFlowScheduleGenerator` rejects the request with `DomainValidationException` instead of guessing a stub convention.
- **Business-Day Conventions & Holiday Calendars:** `Following`, `Modified Following`, `Preceding`, and market holiday calendars are not supported in Phase 5; schedule dates are unadjusted calendar dates.
- **Amortizing / Floating / Step-Up Bonds:** Unsupported in Phase 5.

---

## 8. Worked Example

**Inputs:**
- `Bond`: `USD`, `faceValue = 1000.00`, `issueDate = 2025-01-01`, `maturityDate = 2026-01-01`
- `BondTerms`: `couponRate = 0.05` (`5%`), `SEMIANNUAL`, `REGULAR`, `ACT_365_FIXED`

**Steps:**
1. Period count: 12 months / 6 months per period = 2 periods:
   - Period 1: `[2025-01-01, 2025-07-01)` (`181` actual days)
   - Period 2: `[2025-07-01, 2026-01-01)` (`184` actual days)
2. Period 1 coupon:
   - `yearFraction = 181 / 365 = 0.4958904109589041`
   - `1000 * 0.05 * 0.4958904109589041 = 24.794520547945205` -> rounds to **`24.79`** (`HALF_EVEN`, USD scale `2`)
   - Principal: `0.00`, Total: **`24.79`**
3. Period 2 coupon + bullet principal:
   - `yearFraction = 184 / 365 = 0.5041095890410959`
   - `1000 * 0.05 * 0.5041095890410959 = 25.205479452054795` -> rounds to **`25.21`**
   - Principal: `1000.00`, Total: **`1025.21`**
