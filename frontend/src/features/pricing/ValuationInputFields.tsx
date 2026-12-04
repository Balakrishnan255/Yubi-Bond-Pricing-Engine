import {
  useEffect,
  useState,
  type Dispatch,
  type SetStateAction,
} from 'react';
import { isRequestAborted } from '../../services/apiClient';
import { listBonds } from '../../services/bondService';
import { getSnapshot, listSnapshots } from '../../services/marketDataService';
import type { BondSummaryResponse } from '../../types/bond';
import {
  COMPOUNDING_CONVENTIONS,
  DAY_COUNT_CONVENTIONS,
  type CompoundingConvention,
  type DayCountConvention,
} from '../../types/common';
import type {
  MarketDataSnapshotResponse,
  MarketDataSnapshotSummaryResponse,
} from '../../types/marketData';
import type { BondValuationRequest } from '../../types/pricing';
import { formatEnumLabel, formatFractionAsPercent, todayIsoDate } from '../../utils/formatters';

export type YieldInputMode = 'DIRECT_YIELD' | 'SNAPSHOT';

export interface ValuationFormState {
  bondId: string;
  valuationDate: string;
  yieldMode: YieldInputMode;
  marketYield: string;
  snapshotId: string;
  marketDataReference: string;
  dayCountConvention: DayCountConvention;
  compoundingConvention: CompoundingConvention;
  persistRecord: boolean;
}

export function createDefaultValuationState(bondId = ''): ValuationFormState {
  return {
    bondId,
    valuationDate: todayIsoDate(),
    yieldMode: 'DIRECT_YIELD',
    marketYield: '0.06',
    snapshotId: '',
    marketDataReference: '',
    dayCountConvention: 'THIRTY_360_US',
    compoundingConvention: 'ANNUAL',
    persistRecord: false,
  };
}

export function validateValuationState(
  state: ValuationFormState
): { request: BondValuationRequest | null; errors: Record<string, string> } {
  const errors: Record<string, string> = {};

  if (!state.bondId.trim()) {
    errors.bondId = 'Select a bond from the catalog.';
  }
  if (!state.valuationDate) {
    errors.valuationDate = 'Valuation date is required.';
  }

  let parsedYield: number | null = null;
  let snapshotId: string | null = null;
  let marketDataReference: string | null = null;

  if (state.yieldMode === 'DIRECT_YIELD') {
    const trimmed = state.marketYield.trim();
    if (!trimmed) {
      errors.marketYield = 'Market yield (decimal fraction) is required.';
    } else {
      const numeric = Number(trimmed);
      if (Number.isNaN(numeric) || !Number.isFinite(numeric)) {
        errors.marketYield = 'Market yield must be a valid finite number.';
      } else {
        parsedYield = numeric;
      }
    }
  } else {
    if (!state.snapshotId.trim()) {
      errors.snapshotId = 'Select a market-data snapshot.';
    } else {
      snapshotId = state.snapshotId.trim();
    }
    if (!state.marketDataReference.trim()) {
      errors.marketDataReference = 'Select or enter an observation ID.';
    } else {
      marketDataReference = state.marketDataReference.trim();
    }
  }

  if (Object.keys(errors).length > 0) {
    return { request: null, errors };
  }

  return {
    request: {
      bondId: state.bondId.trim(),
      valuationDate: state.valuationDate,
      marketYield: parsedYield,
      snapshotId,
      marketDataReference,
      dayCountConvention: state.dayCountConvention,
      compoundingConvention: state.compoundingConvention,
      persistRecord: state.persistRecord,
    },
    errors: {},
  };
}

interface ValuationInputFieldsProps {
  idPrefix: string;
  value: ValuationFormState;
  onChange: Dispatch<SetStateAction<ValuationFormState>>;
  bonds: BondSummaryResponse[];
  snapshots: MarketDataSnapshotSummaryResponse[];
  showPersistToggle?: boolean;
  fieldErrors?: Record<string, string>;
}

export function ValuationInputFields({
  idPrefix,
  value,
  onChange,
  bonds,
  snapshots,
  showPersistToggle = false,
  fieldErrors = {},
}: ValuationInputFieldsProps) {
  const [snapshotDetail, setSnapshotDetail] = useState<MarketDataSnapshotResponse | null>(null);
  const [isLoadingObs, setIsLoadingObs] = useState(false);

  useEffect(() => {
    const snapshotId = value.snapshotId.trim();
    if (value.yieldMode !== 'SNAPSHOT' || !snapshotId) {
      setSnapshotDetail(null);
      setIsLoadingObs(false);
      return;
    }

    const controller = new AbortController();
    let active = true;
    setIsLoadingObs(true);

    void getSnapshot(snapshotId, controller.signal)
      .then((detail) => {
        if (!active) {
          return;
        }
        setSnapshotDetail(detail);
        if (detail.observations.length > 0) {
          const fallbackObservationId = detail.observations[0].observationId;
          onChange((prev) => {
            if (
              prev.yieldMode !== 'SNAPSHOT' ||
              prev.snapshotId.trim() !== snapshotId ||
              detail.observations.some(
                (obs) => obs.observationId === prev.marketDataReference
              )
            ) {
              return prev;
            }
            return {
              ...prev,
              marketDataReference: fallbackObservationId,
            };
          });
        }
      })
      .catch((error) => {
        if (!active || isRequestAborted(error)) {
          return;
        }
        setSnapshotDetail(null);
      })
      .finally(() => {
        if (active) {
          setIsLoadingObs(false);
        }
      });

    return () => {
      active = false;
      controller.abort();
    };
  }, [value.yieldMode, value.snapshotId, onChange]);

  const numericYieldPreview = Number(value.marketYield);
  const hasNumericPreview =
    value.marketYield.trim().length > 0 && !Number.isNaN(numericYieldPreview);

  return (
    <div className="form-grid">
      <div className="form-field">
        <label htmlFor={`${idPrefix}-bondId`}>Catalog Bond</label>
        <select
          id={`${idPrefix}-bondId`}
          value={value.bondId}
          onChange={(e) => onChange({ ...value, bondId: e.target.value })}
        >
          <option value="">-- Select a bond --</option>
          {bonds.map((b) => (
            <option key={b.bondId} value={b.bondId}>
              {b.bondId} — {b.name} ({b.currency}, {formatFractionAsPercent(b.couponRate, 2)})
            </option>
          ))}
        </select>
        {fieldErrors.bondId && <span className="field-error">{fieldErrors.bondId}</span>}
      </div>

      <div className="form-field">
        <label htmlFor={`${idPrefix}-valuationDate`}>Valuation Date</label>
        <input
          id={`${idPrefix}-valuationDate`}
          type="date"
          value={value.valuationDate}
          onChange={(e) => onChange({ ...value, valuationDate: e.target.value })}
        />
        {fieldErrors.valuationDate && (
          <span className="field-error">{fieldErrors.valuationDate}</span>
        )}
      </div>

      <div className="form-field">
        <label htmlFor={`${idPrefix}-yieldMode`}>Yield Input Source</label>
        <select
          id={`${idPrefix}-yieldMode`}
          value={value.yieldMode}
          onChange={(e) =>
            onChange({
              ...value,
              yieldMode: e.target.value as YieldInputMode,
            })
          }
        >
          <option value="DIRECT_YIELD">Direct Market Yield (Decimal Fraction)</option>
          <option value="SNAPSHOT">Imported Market-Data Snapshot</option>
        </select>
      </div>

      {value.yieldMode === 'DIRECT_YIELD' ? (
        <div className="form-field">
          <label htmlFor={`${idPrefix}-marketYield`}>
            Market Yield (Decimal Fraction)
          </label>
          <input
            id={`${idPrefix}-marketYield`}
            type="number"
            step="0.0001"
            placeholder="0.06"
            value={value.marketYield}
            onChange={(e) => onChange({ ...value, marketYield: e.target.value })}
          />
          <span className="field-hint">
            Example: <code>0.06</code> = 6.0000%
            {hasNumericPreview
              ? ` (Current: ${formatFractionAsPercent(numericYieldPreview, 4)})`
              : ''}
          </span>
          {fieldErrors.marketYield && (
            <span className="field-error">{fieldErrors.marketYield}</span>
          )}
        </div>
      ) : (
        <>
          <div className="form-field">
            <label htmlFor={`${idPrefix}-snapshotId`}>Market-Data Snapshot</label>
            <select
              id={`${idPrefix}-snapshotId`}
              value={value.snapshotId}
              onChange={(e) =>
                onChange({
                  ...value,
                  snapshotId: e.target.value,
                  marketDataReference: '',
                })
              }
            >
              <option value="">-- Select snapshot --</option>
              {snapshots.map((s) => (
                <option key={s.snapshotId} value={s.snapshotId}>
                  {s.sourceFile} ({s.observationCount} obs) — {s.snapshotId.slice(0, 8)}...
                </option>
              ))}
            </select>
            {fieldErrors.snapshotId && (
              <span className="field-error">{fieldErrors.snapshotId}</span>
            )}
          </div>

          <div className="form-field">
            <label htmlFor={`${idPrefix}-marketDataReference`}>
              Market Observation Reference
            </label>
            {snapshotDetail && snapshotDetail.observations.length > 0 ? (
              <select
                id={`${idPrefix}-marketDataReference`}
                value={value.marketDataReference}
                disabled={isLoadingObs}
                onChange={(e) =>
                  onChange({ ...value, marketDataReference: e.target.value })
                }
              >
                {snapshotDetail.observations.map((obs) => (
                  <option key={obs.observationId} value={obs.observationId}>
                    {obs.observationId} — {obs.instrumentReference} ({obs.currency},{' '}
                    {formatFractionAsPercent(obs.yield, 4)})
                  </option>
                ))}
              </select>
            ) : (
              <input
                id={`${idPrefix}-marketDataReference`}
                type="text"
                placeholder={isLoadingObs ? 'Loading observations...' : 'e.g. OBS-10Y'}
                value={value.marketDataReference}
                onChange={(e) =>
                  onChange({ ...value, marketDataReference: e.target.value })
                }
              />
            )}
            {fieldErrors.marketDataReference && (
              <span className="field-error">{fieldErrors.marketDataReference}</span>
            )}
          </div>
        </>
      )}

      <div className="form-field">
        <label htmlFor={`${idPrefix}-dayCount`}>Discount Day-Count Convention</label>
        <select
          id={`${idPrefix}-dayCount`}
          value={value.dayCountConvention}
          onChange={(e) =>
            onChange({
              ...value,
              dayCountConvention: e.target.value as DayCountConvention,
            })
          }
        >
          {DAY_COUNT_CONVENTIONS.map((dc) => (
            <option key={dc} value={dc}>
              {formatEnumLabel(dc)}
            </option>
          ))}
        </select>
      </div>

      <div className="form-field">
        <label htmlFor={`${idPrefix}-compounding`}>Compounding Convention</label>
        <select
          id={`${idPrefix}-compounding`}
          value={value.compoundingConvention}
          onChange={(e) =>
            onChange({
              ...value,
              compoundingConvention: e.target.value as CompoundingConvention,
            })
          }
        >
          {COMPOUNDING_CONVENTIONS.map((cc) => (
            <option key={cc} value={cc}>
              {formatEnumLabel(cc)}
            </option>
          ))}
        </select>
      </div>

      {showPersistToggle && (
        <div className="form-field form-field-checkbox">
          <label htmlFor={`${idPrefix}-persistRecord`} className="checkbox-label">
            <input
              id={`${idPrefix}-persistRecord`}
              type="checkbox"
              checked={value.persistRecord}
              onChange={(e) =>
                onChange({ ...value, persistRecord: e.target.checked })
              }
            />
            <span>Persist audit valuation record in PostgreSQL</span>
          </label>
        </div>
      )}
    </div>
  );
}

/**
 * Helper hook for valuation/analytics/batch pages to fetch catalog bonds and snapshot summaries.
 */
export function useCatalogAndSnapshots() {
  const [bonds, setBonds] = useState<BondSummaryResponse[]>([]);
  const [snapshots, setSnapshots] = useState<MarketDataSnapshotSummaryResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    let active = true;
    setLoading(true);
    setLoadError(null);

    Promise.all([
      listBonds({ page: 0, size: 100 }, controller.signal),
      listSnapshots(0, 100, controller.signal),
    ])
      .then(([bondPage, snapshotPage]) => {
        if (!active) {
          return;
        }
        setBonds(bondPage.content);
        setSnapshots(snapshotPage.content);
      })
      .catch((error) => {
        if (!active || isRequestAborted(error)) {
          return;
        }
        setLoadError(
          error instanceof Error ? error.message : 'Unable to load catalog references'
        );
      })
      .finally(() => {
        if (active) {
          setLoading(false);
        }
      });

    return () => {
      active = false;
      controller.abort();
    };
  }, []);

  return { bonds, snapshots, loading, loadError };
}
