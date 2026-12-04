import { useState, type FormEvent } from 'react';
import { EmptyState } from '../components/common/EmptyState';
import { FeedbackBanner } from '../components/common/FeedbackBanner';
import { LoadingState } from '../components/common/LoadingState';
import {
  createDefaultValuationState,
  useCatalogAndSnapshots,
  validateValuationState,
  ValuationInputFields,
  type ValuationFormState,
} from '../features/pricing/ValuationInputFields';
import { calculateSensitivity } from '../services/analyticsService';
import { ApiClientError } from '../services/apiClient';
import type { YieldSensitivityResponse } from '../types/sensitivity';
import {
  formatCurrency,
  formatDecimal,
  formatEnumLabel,
  formatFractionAsPercent,
} from '../utils/formatters';

interface SensitivityPageProps {
  onSensitivityCompleted?: (result: YieldSensitivityResponse) => void;
}

export function SensitivityPage({ onSensitivityCompleted }: SensitivityPageProps) {
  const { bonds, snapshots, loading: isLoadingCatalog, loadError } = useCatalogAndSnapshots();
  const [valuationState, setValuationState] = useState<ValuationFormState>(() =>
    createDefaultValuationState()
  );
  const [clientErrors, setClientErrors] = useState<Record<string, string>>({});
  const [isCalculating, setIsCalculating] = useState(false);
  const [result, setResult] = useState<YieldSensitivityResponse | null>(null);
  const [apiError, setApiError] = useState<{
    message: string;
    fieldErrors?: Record<string, string>;
  } | null>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (isCalculating) {
      return;
    }

    const { request, errors } = validateValuationState(valuationState);
    setClientErrors(errors);
    if (!request) {
      return;
    }

    setIsCalculating(true);
    setApiError(null);
    try {
      const response = await calculateSensitivity({
        valuationRequest: { ...request, persistRecord: false },
      });
      setResult(response);
      onSensitivityCompleted?.(response);
    } catch (error) {
      const apiErr = error instanceof ApiClientError ? error : null;
      setApiError({
        message: apiErr?.message ?? 'Yield sensitivity calculation failed.',
        fieldErrors: apiErr?.fieldErrors,
      });
    } finally {
      setIsCalculating(false);
    }
  }

  const chartMetrics = result
    ? [
        { label: 'Macaulay Dur', value: result.macaulayDuration, color: '#3b82f6' },
        { label: 'Modified Dur', value: result.modifiedDuration, color: '#0ea5e9' },
        { label: 'DV01', value: result.dv01, color: '#22c55e' },
        { label: 'Convexity', value: result.convexity, color: '#a855f7' },
      ]
    : [];
  const maxMetric = chartMetrics.reduce(
    (max, item) => Math.max(max, Math.abs(item.value)),
    0
  );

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
        <h2 className="card-title">Yield Sensitivity Analytics</h2>
        <p className="muted-text">
          Computes analytical Macaulay duration, modified duration, DV01, and convexity using the
          backend sensitivity engine.
        </p>

        {isLoadingCatalog ? (
          <LoadingState label="Loading catalog instruments..." />
        ) : bonds.length === 0 ? (
          <EmptyState
            title="No Bonds Available"
            description="Create a bond in the Bond Catalog to analyze yield sensitivity."
          />
        ) : (
          <form onSubmit={handleSubmit} noValidate>
            <ValuationInputFields
              idPrefix="sensitivity"
              value={valuationState}
              onChange={setValuationState}
              bonds={bonds}
              snapshots={snapshots}
              showPersistToggle={false}
              fieldErrors={{ ...clientErrors, ...(apiError?.fieldErrors ?? {}) }}
            />

            <div className="button-row-end" style={{ marginTop: 18 }}>
              <button
                type="submit"
                className="primary-button"
                disabled={isCalculating}
              >
                {isCalculating ? 'Analyzing...' : 'Calculate Sensitivity'}
              </button>
            </div>
          </form>
        )}
      </section>

      {isCalculating && <LoadingState label="Running yield sensitivity engine..." />}

      {!isCalculating && result && (
        <>
          <section className="card">
            <div className="card-header-row">
              <div>
                <h3 className="card-title">
                  Risk Metrics &mdash; <code>{result.bondId}</code>
                </h3>
                <p className="muted-text" style={{ marginBottom: 0 }}>
                  Valuation Date <strong>{result.valuationDate}</strong> &middot; Yield{' '}
                  <span className="mono-num">
                    {result.valuationYield} ({formatFractionAsPercent(result.valuationYield, 4)})
                  </span>
                </p>
              </div>
              <span className="pill-badge">
                {result.futureCashFlowCount} future cash flow
                {result.futureCashFlowCount === 1 ? '' : 's'}
              </span>
            </div>

            <div className="kpi-grid" style={{ marginTop: 16 }}>
              <div className="kpi-card">
                <div className="kpi-label">Macaulay Duration (Years)</div>
                <div className="kpi-value mono-num">
                  {formatDecimal(result.macaulayDuration, 4, 8)}
                </div>
                <div className="kpi-caption">
                  Present-value-weighted average time to receipt of cash flows.
                </div>
              </div>

              <div className="kpi-card">
                <div className="kpi-label">Modified Duration</div>
                <div className="kpi-value mono-num">
                  {formatDecimal(result.modifiedDuration, 4, 8)}
                </div>
                <div className="kpi-caption">
                  First-order percentage dirty-price change per +1.00 (100%) parallel yield shift.
                </div>
              </div>

              <div className="kpi-card kpi-highlight">
                <div className="kpi-label">DV01 ({result.currency} / 1 bp)</div>
                <div className="kpi-value mono-num">
                  {formatCurrency(result.dv01, result.currency)}
                </div>
                <div className="kpi-caption">
                  Dollar value of 1 basis point (<code>{result.dv01SignConvention}</code>).
                </div>
              </div>

              <div className="kpi-card kpi-accent">
                <div className="kpi-label">Convexity</div>
                <div className="kpi-value mono-num">
                  {formatDecimal(result.convexity, 4, 8)}
                </div>
                <div className="kpi-caption">
                  Second-order price curvature adjustment with respect to yield.
                </div>
              </div>
            </div>

            <dl className="kv-grid" style={{ marginTop: 16 }}>
              <div className="kv-box">
                <dt>Currency</dt>
                <dd>{result.currency}</dd>
              </div>
              <div className="kv-box">
                <dt>Compounding</dt>
                <dd>{formatEnumLabel(result.compoundingConvention)}</dd>
              </div>
              <div className="kv-box">
                <dt>Day-Count Convention</dt>
                <dd>{formatEnumLabel(result.discountDayCountConvention)}</dd>
              </div>
              <div className="kv-box">
                <dt>Unrounded Dirty Price</dt>
                <dd className="mono-num">
                  {formatDecimal(result.unroundedDirtyPrice, 4, 10)}
                </dd>
              </div>
            </dl>
          </section>

          <section className="card">
            <h3 className="card-title">API Sensitivity Metric Comparison</h3>
            <p className="muted-text">
              Relative magnitude of the four metrics returned by{' '}
              <code>POST /api/v1/analytics/sensitivity</code>.
            </p>
            <div className="svg-chart-wrap" aria-label="Yield sensitivity metrics chart">
              <svg viewBox="0 0 520 170" className="svg-chart" role="img">
                {chartMetrics.map((item, idx) => {
                  const x = 36 + idx * 120;
                  const height =
                    maxMetric > 0
                      ? Math.max(4, (Math.abs(item.value) / maxMetric) * 105)
                      : 4;
                  const y = 128 - height;
                  return (
                    <g key={item.label}>
                      <rect
                        x={x}
                        y={y}
                        width={64}
                        height={height}
                        rx={4}
                        fill={item.color}
                      />
                      <text
                        x={x + 32}
                        y={y - 6}
                        textAnchor="middle"
                        fill="#e2e8f0"
                        fontSize="11"
                      >
                        {formatDecimal(item.value, 2, 4)}
                      </text>
                      <text
                        x={x + 32}
                        y={148}
                        textAnchor="middle"
                        fill="#94a3b8"
                        fontSize="11"
                      >
                        {item.label}
                      </text>
                    </g>
                  );
                })}
              </svg>
            </div>
          </section>
        </>
      )}
    </div>
  );
}
