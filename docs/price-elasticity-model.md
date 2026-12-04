# BondX Price Elasticity of Demand Model (`com.bondx.engine.elasticity`)

## 1. Overview & Architecture

The `com.bondx.engine.elasticity` module models investor demand response to changes in bond price under a deterministic constant-elasticity demand curve. It is completely separate from fixed-income valuation (`com.bondx.engine.pricing`) and yield sensitivity (`com.bondx.engine.sensitivity`):

- **`DemandReferencePoint`**: Immutable `(P0, Q0)` benchmark observation where $P_0 > 0$ and $Q_0 > 0$.
- **`PriceElasticityCoefficient`**: Immutable signed coefficient $E < 0$ classifying demand into `ELASTIC` ($E < -1$), `UNIT_ELASTIC` ($E = -1$), or `INELASTIC` ($-1 < E < 0$).
- **`DemandCalculationRequest`**: Immutable request combining proposed price $P > 0$, `DemandReferencePoint`, and `PriceElasticityCoefficient`.
- **`PriceElasticityEngine`**: Pure Java `BigDecimal` calculator evaluating $Q = Q_0 \cdot (P / P_0)^E$ via `ch.obermuhlner:big-math` (`BigDecimalMath.pow`) at `40` significant digits with zero binary floating-point usage.
- **`DemandCalculationResult` & `DemandCalculationMetadata`**: Immutable outputs exposing rounded quantities/percentages plus unrounded 40-digit intermediate values.
- **`BondValuationDemandAdapter`**: Optional thin boundary adapter passing `BondValuationResult.dirtyPrice()` into `PriceElasticityEngine` without coupling demand modeling back into `BondPricingEngine`.

---

## 2. Price Elasticity vs. Yield Sensitivity (Critical Distinction)

| Dimension | Price Elasticity of Demand (`com.bondx.engine.elasticity`) | Yield Sensitivity (`com.bondx.engine.sensitivity`) |
|---|---|---|
| **Domain** | Microeconomic quantity demanded ($Q$) vs. bond price ($P$) | Contractual bond price ($P$) vs. market yield ($y$) |
| **Underlying driver** | Investor demand curve parameter $E$ | Fixed-income discounted cash flows $(CF_i, t_i, y)$ |
| **Key metrics** | Estimated quantity $Q$, $\% \Delta P$, $\% \Delta Q$ | Macaulay duration, Modified duration, DV01, Convexity |
| **Calibration need** | Requires external empirical order-book/trade demand data | Determined mathematically from bond terms and yield |

---

## 3. Constant-Elasticity Demand Formula & Sign Convention

Given reference price $P_0 > 0$, reference demand quantity $Q_0 > 0$, proposed price $P > 0$, and signed price elasticity of demand $E < 0$:

$$Q = Q_0 \left(\frac{P}{P_0}\right)^E$$

### Sign Convention & Economic Regimes

This module enforces the standard downward-sloping demand sign convention (**$E < 0$**; null, zero, and positive values are rejected with `DomainValidationException`):

- **`E < -1` (`ELASTIC`)**: Quantity changes more than proportionally in the opposite direction (e.g., `E = -2` implies a `+1%` price increase yields roughly a `-2%` demand decrease locally).
- **`E == -1` (`UNIT_ELASTIC`)**: Constant-expenditure curve where total expenditure remains invariant ($P \cdot Q = P_0 \cdot Q_0$).
- **`-1 < E < 0` (`INELASTIC`)**: Demand responds less than proportionally to price changes (e.g., `E = -0.5`).

---

## 4. Exact Finite Percentage Changes vs. Local Elasticity

Percentage fields are reported in **percentage points** (for example, `1.00000000` means `+1%`):

1. **Exact price change percentage:**
   $$\%\Delta P = \frac{P - P_0}{P_0} \times 100$$

2. **Exact constant-elasticity demand change percentage (finite price move):**
   $$\%\Delta Q_{\text{exact}} = \frac{Q - Q_0}{Q_0} \times 100 = \left[\left(\frac{P}{P_0}\right)^E - 1\right] \times 100$$

3. **Local (first-order) elasticity approximation (infinitesimal price move):**
   $$\%\Delta Q_{\text{local}} = E \cdot \%\Delta P$$

As $P \to P_0$, $\%\Delta Q_{\text{exact}}$ converges to $\%\Delta Q_{\text{local}}$ ($O((\Delta P / P_0)^2)$ difference). For large finite price moves (for example, $+25\%$ with $E = -2$), the exact power law gives $(1.25)^{-2} - 1 = -36\%$ whereas local linear extrapolation gives $-50\%$. Both values are reported explicitly in `DemandCalculationResult` and `DemandCalculationMetadata`.

---

## 5. Precision, Rounding & Validation Policy

- **Internal precision:** All ratios, percentage changes, and `BigDecimalMath.pow(P / P0, E)` use `40` significant digits (`MathContext(40, RoundingMode.HALF_EVEN)`), reusing `PricingPrecision.INTERNAL_MATH_CONTEXT`.
- **Output boundary rounding (`RoundingMode.HALF_EVEN`):**
  - `estimatedDemandQuantity`: `6` decimal places (`ElasticityPrecision.QUANTITY_OUTPUT_SCALE`).
  - `priceChangePercentage`, `demandChangePercentage`, `localLinearDemandChangePercentage`: `8` decimal places (`ElasticityPrecision.PERCENTAGE_OUTPUT_SCALE`).
  - Unrounded 40-digit intermediate values remain available on `DemandCalculationResult.metadata()`.
- **Validation guards (`DomainValidationException`):**
  - Strictly positive $P_0 > 0$, $Q_0 > 0$, $P > 0$.
  - Strictly negative signed $E < 0$.
  - Catching arithmetic overflow or underflow to zero/non-positive rounded quantity.

---

## 6. Model Assumptions, Limitations & Empirical Calibration Requirement

1. **Constant elasticity globally:** Assumes $E = \frac{d \ln Q}{d \ln P}$ stays constant across the entire price range $[P_0, P]$, which may overstate or understate demand tails under extreme dislocations.
2. **Ceteris paribus assumption:** Holds all non-price factors constant (credit spreads, benchmark Treasury yields, liquidity, investor risk appetite, competing issuance).
3. **Positive price/quantity domain only:** Cannot model zero or negative prices or zero reference demand without re-parameterization.
4. **Empirical calibration required before forecasting:** Supplied values of $Q_0$, $P_0$, and $E$ are user inputs for scenario analysis; the engine neither fabricates demand data nor predicts live investor order flow without historical primary/secondary distribution data and econometric calibration.
