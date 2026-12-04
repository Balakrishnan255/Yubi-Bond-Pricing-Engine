import { useState, type FormEvent } from 'react';
import { FeedbackBanner } from '../components/common/FeedbackBanner';
import { LoadingState } from '../components/common/LoadingState';
import {
  createDefaultValuationState,
  useCatalogAndSnapshots,
  validateValuationState,
  ValuationInputFields,
  type ValuationFormState,
} from '../features/pricing/ValuationInputFields';
import { calculateElasticity } from '../services/analyticsService';
import { ApiClientError } from '../services/apiClient';
import type {
  DemandCalculationRequest,
  DemandCalculationResponse,
  ElasticityRegime,
} from '../types/elasticity';
import {
  formatDecimal,
  formatPercentagePoints,
} from '../utils/formatters';

interface ElasticityPageProps {
  onElasticityCompleted?: (result: DemandCalculationResponse) => void;
}

const REGIME_LABELS: Record<ElasticityRegime, { badge: string; className: string }> = {
  ELASTIC: { badge: 'Elastic Demand (|E| > 1)', className: 'status-pill status-up' },
  UNIT_ELASTIC: { badge: 'Unit-Elastic Demand (|E| = 1)', className: 'status-pill status-checking' },
  INELASTIC: { badge: 'Inelastic Demand (|E| < 1)', className: 'status-pill status-down' },
};

export function ElasticityPage({ onElasticityCompleted }: ElasticityPageProps) {
  const { bonds, snapshots, loading: isLoadingCatalog, loadError } = useCatalogAndSnapshots();

  const [priceInputMode, setPriceInputMode] = useState<'EXPLICIT_PRICE' | 'VALUATION'>(
    'EXPLICIT_PRICE'
  );
  const [proposedPrice, setProposedPrice] = useState('950.00');
  const [referencePrice, setReferencePrice] = useState('1000.00');
  const [referenceDemandQuantity, setReferenceDemandQuantity] = useState('1000.00');
  const [elasticityCoefficient, setElasticityCoefficient] = useState('-1.50');
  const [valuationState, setValuationState] = useState<ValuationFormState>(() =>
    createDefaultValuationState()
  );

  const [clientErrors, setClientErrors] = useState<Record<string, string>>({});
  const [isCalculating, setIsCalculating] = useState(false);
  const [result, setResult] = useState<DemandCalculationResponse | null>(null);
  const [apiError, setApiError] = useState<{
    message: string;
    fieldErrors?: Record<string, string>;
  } | null>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (isCalculating) {
      return;
    }

    const errors: Record<string, string> = {};
    const refPriceNum = Number(referencePrice);
    if (!referencePrice.trim() || Number.isNaN(refPriceNum) || refPriceNum <= 0) {
      errors.referencePrice = 'Reference price P0 must be strictly positive.';
    }
    const refQtyNum = Number(referenceDemandQuantity);
    if (!referenceDemandQuantity.trim() || Number.isNaN(refQtyNum) || refQtyNum <= 0) {
      errors.referenceDemandQuantity = 'Reference quantity Q0 must be strictly positive.';
    }
    const elasticityNum = Number(elasticityCoefficient);
    if (
      !elasticityCoefficient.trim() ||
      Number.isNaN(elasticityNum) ||
      elasticityNum >= 0
    ) {
      errors.elasticityCoefficient =
        'Elasticity coefficient E must be strictly negative (< 0).';
    }

    let payload: DemandCalculationRequest | null = null;
    if (priceInputMode === 'EXPLICIT_PRICE') {
      const propNum = Number(proposedPrice);
      if (!proposedPrice.trim() || Number.isNaN(propNum) || propNum <= 0) {
        errors.proposedPrice = 'Proposed price P must be strictly positive.';
      }
      if (Object.keys(errors).length === 0) {
        payload = {
          proposedPrice: propNum,
          referencePrice: refPriceNum,
          referenceDemandQuantity: refQtyNum,
          elasticityCoefficient: elasticityNum,
        };
      }
    } else {
      const valResult = validateValuationState(valuationState);
      Object.assign(errors, valResult.errors);
      if (Object.keys(errors).length === 0 && valResult.request) {
        payload = {
          valuationRequest: { ...valResult.request, persistRecord: false },
          referencePrice: refPriceNum,
          referenceDemandQuantity: refQtyNum,
          elasticityCoefficient: elasticityNum,
        };
      }
    }

    setClientErrors(errors);
    if (!payload) {
      return;
    }

    setIsCalculating(true);
    setApiError(null);
    try {
      const response = await calculateElasticity(payload);
      setResult(response);
      onElasticityCompleted?.(response);
    } catch (error) {
      const apiErr = error instanceof ApiClientError ? error : null;
      setApiError({
        message: apiErr?.message ?? 'Price elasticity calculation failed.',
        fieldErrors: apiErr?.fieldErrors,
      });
    } finally {
      setIsCalculating(false);
    }
  }

  const allErrors = { ...clientErrors, ...(apiError?.fieldErrors ?? {}) };

  return (
    <div className="page-stack">
      {loadError && <FeedbackBanner variant="warning" message={loadError} />}

      {apiError && (
        <FeedbackBanner
          variant="error"
          message={apiError.message}
          fieldErrors={apiError.fieldErrors}
          onDismiss={() => setApiError(null)}
        />
      )}

      <section className="card">
        <h2 className="card-title">Constant-Elasticity Demand Model</h2>
        <p className="muted-text">
          Uses the backend demand engine (<code>Q = Q0 &times; (P / P0)^E</code> for{' '}
          <code>E &lt; 0</code>). Supply either an explicit proposed bond price or a live
          bond valuation input whose calculated dirty price drives <code>P</code>.
        </p>

        <div className="tab-strip" role="tablist" aria-label="Proposed Price Source">
          <button
            type="button"
            role="tab"
            aria-selected={priceInputMode === 'EXPLICIT_PRICE'}
            className={`tab-button ${
              priceInputMode === 'EXPLICIT_PRICE' ? 'tab-button-active' : ''
            }`}
            onClick={() => {
              setPriceInputMode('EXPLICIT_PRICE');
              setClientErrors({});
            }}
          >
            Explicit Proposed Price
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={priceInputMode === 'VALUATION'}
            className={`tab-button ${
              priceInputMode === 'VALUATION' ? 'tab-button-active' : ''
            }`}
            onClick={() => {
              setPriceInputMode('VALUATION');
              setClientErrors({});
            }}
          >
            Valuation-Driven Dirty Price
          </button>
        </div>

        <form onSubmit={handleSubmit} noValidate style={{ marginTop: 16 }}>
          <div className="form-grid">
            <div className="form-field">
              <label htmlFor="elast-refPrice">Reference Price (P0)</label>
              <input
                id="elast-refPrice"
                type="number"
                step="0.01"
                value={referencePrice}
                onChange={(e) => setReferencePrice(e.target.value)}
              />
              {allErrors.referencePrice && (
                <span className="field-error">{allErrors.referencePrice}</span>
              )}
            </div>

            <div className="form-field">
              <label htmlFor="elast-refQty">Reference Demand Quantity (Q0)</label>
              <input
                id="elast-refQty"
                type="number"
                step="0.01"
                value={referenceDemandQuantity}
                onChange={(e) => setReferenceDemandQuantity(e.target.value)}
              />
              {allErrors.referenceDemandQuantity && (
                <span className="field-error">{allErrors.referenceDemandQuantity}</span>
              )}
            </div>

            <div className="form-field">
              <label htmlFor="elast-coeff">
                Price Elasticity Coefficient (E &lt; 0)
              </label>
              <input
                id="elast-coeff"
                type="number"
                step="0.05"
                value={elasticityCoefficient}
                onChange={(e) => setElasticityCoefficient(e.target.value)}
              />
              {allErrors.elasticityCoefficient && (
                <span className="field-error">{allErrors.elasticityCoefficient}</span>
              )}
            </div>

            {priceInputMode === 'EXPLICIT_PRICE' && (
              <div className="form-field">
                <label htmlFor="elast-proposedPrice">Proposed Price (P)</label>
                <input
                  id="elast-proposedPrice"
                  type="number"
                  step="0.01"
                  value={proposedPrice}
                  onChange={(e) => setProposedPrice(e.target.value)}
                />
                {allErrors.proposedPrice && (
                  <span className="field-error">{allErrors.proposedPrice}</span>
                )}
              </div>
            )}
          </div>

          {priceInputMode === 'VALUATION' && (
            <div style={{ marginTop: 18 }}>
              <h3 className="section-subheading">Valuation Inputs Driving Dirty Price (P)</h3>
              {isLoadingCatalog ? (
                <LoadingState label="Loading catalog instruments..." />
              ) : (
                <ValuationInputFields
                  idPrefix="elasticity"
                  value={valuationState}
                  onChange={setValuationState}
                  bonds={bonds}
                  snapshots={snapshots}
                  showPersistToggle={false}
                  fieldErrors={allErrors}
                />
              )}
            </div>
          )}

          <div className="button-row-end" style={{ marginTop: 18 }}>
            <button
              type="submit"
              className="primary-button"
              disabled={isCalculating}
            >
              {isCalculating ? 'Estimating Demand...' : 'Estimate Demand'}
            </button>
          </div>
        </form>
      </section>

      {isCalculating && <LoadingState label="Computing demand elasticity..." />}

      {!isCalculating && result && (
        <section className="card">
          <div className="card-header-row">
            <h3 className="card-title">Demand Elasticity Output</h3>
            <span className={REGIME_LABELS[result.elasticityRegime].className}>
              <span className="status-dot" />
              <span>{REGIME_LABELS[result.elasticityRegime].badge}</span>
            </span>
          </div>

          <div className="kpi-grid" style={{ marginTop: 14 }}>
            <div className="kpi-card">
              <div className="kpi-label">Reference &rarr; Proposed Price</div>
              <div className="kpi-value mono-num">
                {formatDecimal(result.referencePrice, 2, 4)} &rarr;{' '}
                {formatDecimal(result.proposedPrice, 2, 4)}
              </div>
              <div className="kpi-caption">
                Price Change: <strong>{formatPercentagePoints(result.priceChangePercentage)}</strong>
              </div>
            </div>

            <div className="kpi-card kpi-highlight">
              <div className="kpi-label">Estimated Demand Quantity</div>
              <div className="kpi-value mono-num">
                {formatDecimal(result.estimatedDemandQuantity, 2, 6)}
              </div>
              <div className="kpi-caption">
                From Reference Quantity Q0 = {formatDecimal(result.referenceDemandQuantity, 2, 4)}
              </div>
            </div>

            <div className="kpi-card">
              <div className="kpi-label">Demand Change (%)</div>
              <div className="kpi-value mono-num">
                {formatPercentagePoints(result.demandChangePercentage)}
              </div>
              <div className="kpi-caption">
                Local linear approx:{' '}
                {formatPercentagePoints(result.localLinearDemandChangePercentage)}
              </div>
            </div>

            <div className="kpi-card">
              <div className="kpi-label">Elasticity Coefficient (E)</div>
              <div className="kpi-value mono-num">
                {formatDecimal(result.elasticityCoefficient, 2, 6)}
              </div>
              <div className="kpi-caption">
                Sign convention: <code>{result.signConvention}</code>
              </div>
            </div>
          </div>
        </section>
      )}

      <section className="card">
        <h3 className="card-title">Understanding Demand Regimes</h3>
        <div className="regime-grid">
          <div className="regime-box">
            <strong>Elastic (<code>E &lt; -1</code>)</strong>
            <p className="muted-text" style={{ marginBottom: 0 }}>
              Investor demand responds more than proportionally to bond price changes (a 1% price
              rise causes &gt;1% reduction in demand).
            </p>
          </div>
          <div className="regime-box">
            <strong>Unit-Elastic (<code>E = -1</code>)</strong>
            <p className="muted-text" style={{ marginBottom: 0 }}>
              Demand responds proportionally to infinitesimal price changes (total expenditure
              <code>P &times; Q</code> stays constant).
            </p>
          </div>
          <div className="regime-box">
            <strong>Inelastic (<code>-1 &lt; E &lt; 0</code>)</strong>
            <p className="muted-text" style={{ marginBottom: 0 }}>
              Investor demand responds less than proportionally to price changes (a 1% price rise
              causes &lt;1% drop in quantity demanded).
            </p>
          </div>
        </div>
      </section>
    </div>
  );
}
