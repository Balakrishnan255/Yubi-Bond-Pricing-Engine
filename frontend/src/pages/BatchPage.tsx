import { useState, type FormEvent } from 'react';
import { ConfirmDialog } from '../components/common/ConfirmDialog';
import { FeedbackBanner } from '../components/common/FeedbackBanner';
import { LoadingState } from '../components/common/LoadingState';
import { useCatalogAndSnapshots } from '../features/pricing/ValuationInputFields';
import { ValuationResultPanel } from '../features/pricing/ValuationResultPanel';
import { ApiClientError } from '../services/apiClient';
import { executeBatchValuation } from '../services/batchService';
import type {
  BatchExecutionMode,
  BatchValuationItemResponse,
  BatchValuationResponse,
} from '../types/batch';
import {
  COMPOUNDING_CONVENTIONS,
  DAY_COUNT_CONVENTIONS,
  type CompoundingConvention,
  type DayCountConvention,
} from '../types/common';
import {
  formatCurrency,
  formatEnumLabel,
  formatFractionAsPercent,
  todayIsoDate,
} from '../utils/formatters';

interface BatchDraftRow {
  rowKey: string;
  correlationId: string;
  bondId: string;
  valuationDate: string;
  marketYield: string;
  dayCountConvention: DayCountConvention;
  compoundingConvention: CompoundingConvention;
}

interface BatchPageProps {
  onBatchCompleted?: (result: BatchValuationResponse) => void;
}

function createDraftRow(index: number, defaultBondId = ''): BatchDraftRow {
  return {
    rowKey: `row-${Date.now()}-${index}-${Math.random().toString(36).slice(2, 6)}`,
    correlationId: `ITEM-${index}`,
    bondId: defaultBondId,
    valuationDate: todayIsoDate(),
    marketYield: '0.06',
    dayCountConvention: 'THIRTY_360_US',
    compoundingConvention: 'ANNUAL',
  };
}

export function BatchPage({ onBatchCompleted }: BatchPageProps) {
  const { bonds, loading: isLoadingCatalog, loadError } = useCatalogAndSnapshots();

  const [executionMode, setExecutionMode] = useState<BatchExecutionMode>('PARALLEL');
  const [persistResults, setPersistResults] = useState(false);
  const [rows, setRows] = useState<BatchDraftRow[]>(() => [createDraftRow(1)]);
  const [rowErrors, setRowErrors] = useState<Record<string, string>>({});
  const [confirmClearOpen, setConfirmClearOpen] = useState(false);

  const [isExecuting, setIsExecuting] = useState(false);
  const [response, setResponse] = useState<BatchValuationResponse | null>(null);
  const [inspectedItem, setInspectedItem] =
    useState<BatchValuationItemResponse | null>(null);
  const [apiError, setApiError] = useState<{
    message: string;
    fieldErrors?: Record<string, string>;
  } | null>(null);

  function addRow() {
    const firstBond = bonds[0]?.bondId ?? '';
    setRows((prev) => [...prev, createDraftRow(prev.length + 1, firstBond)]);
  }

  function removeRow(rowKey: string) {
    setRows((prev) => (prev.length > 1 ? prev.filter((r) => r.rowKey !== rowKey) : prev));
  }

  function updateRow(rowKey: string, patch: Partial<BatchDraftRow>) {
    setRows((prev) => prev.map((r) => (r.rowKey === rowKey ? { ...r, ...patch } : r)));
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (isExecuting) {
      return;
    }

    const errors: Record<string, string> = {};
    const seenIds = new Set<string>();
    const items = rows.map((row, idx) => {
      const corr = row.correlationId.trim();
      if (!corr) {
        errors[`row-${idx}-corr`] = `Row ${idx + 1}: correlationId is required.`;
      } else if (seenIds.has(corr)) {
        errors[`row-${idx}-corr`] = `Row ${idx + 1}: duplicate correlationId "${corr}".`;
      } else {
        seenIds.add(corr);
      }

      if (!row.bondId.trim()) {
        errors[`row-${idx}-bond`] = `Row ${idx + 1}: bondId is required.`;
      }
      if (!row.valuationDate) {
        errors[`row-${idx}-date`] = `Row ${idx + 1}: valuationDate is required.`;
      }
      const yieldNum = Number(row.marketYield);
      if (!row.marketYield.trim() || Number.isNaN(yieldNum)) {
        errors[`row-${idx}-yield`] = `Row ${idx + 1}: valid numeric yield is required.`;
      }

      return {
        correlationId: corr,
        valuationRequest: {
          bondId: row.bondId.trim(),
          valuationDate: row.valuationDate,
          marketYield: yieldNum,
          dayCountConvention: row.dayCountConvention,
          compoundingConvention: row.compoundingConvention,
          persistRecord: false,
        },
      };
    });

    setRowErrors(errors);
    if (Object.keys(errors).length > 0) {
      return;
    }

    setIsExecuting(true);
    setApiError(null);
    setInspectedItem(null);
    try {
      const batchResult = await executeBatchValuation({
        executionMode,
        persistResults,
        items,
      });
      setResponse(batchResult);
      onBatchCompleted?.(batchResult);
    } catch (error) {
      const apiErr = error instanceof ApiClientError ? error : null;
      setApiError({
        message: apiErr?.message ?? 'Batch execution failed.',
        fieldErrors: apiErr?.fieldErrors,
      });
    } finally {
      setIsExecuting(false);
    }
  }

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
        <div className="card-header-row">
          <div>
            <h2 className="card-title">Batch Valuation Builder</h2>
            <p className="muted-text" style={{ marginBottom: 0 }}>
              Submit multiple independent valuations to <code>POST /api/v1/batches</code>. Item
              outcomes preserve original order and isolate validation/processing errors per item.
            </p>
          </div>
          <div className="button-row">
            {rows.length > 1 && (
              <button
                type="button"
                className="secondary-button"
                disabled={isExecuting}
                onClick={() => setConfirmClearOpen(true)}
              >
                Clear Rows
              </button>
            )}
            <button
              type="button"
              className="secondary-button"
              disabled={isExecuting}
              onClick={addRow}
            >
              + Add Item
            </button>
          </div>
        </div>

        {isLoadingCatalog && <LoadingState label="Loading catalog bond IDs..." />}

        <form onSubmit={handleSubmit} noValidate style={{ marginTop: 16 }}>
          <div className="filter-bar">
            <div className="filter-field">
              <label htmlFor="batch-executionMode">Execution Mode</label>
              <select
                id="batch-executionMode"
                value={executionMode}
                onChange={(e) => setExecutionMode(e.target.value as BatchExecutionMode)}
              >
                <option value="PARALLEL">PARALLEL (Bounded Worker Pool)</option>
                <option value="SEQUENTIAL">SEQUENTIAL (Deterministic Ordering)</option>
              </select>
            </div>

            <div className="filter-field form-field-checkbox">
              <label htmlFor="batch-persistResults" className="checkbox-label">
                <input
                  id="batch-persistResults"
                  type="checkbox"
                  checked={persistResults}
                  onChange={(e) => setPersistResults(e.target.checked)}
                />
                <span>Persist batch audit run &amp; item records</span>
              </label>
            </div>
          </div>

          <datalist id="catalog-bond-ids">
            {bonds.map((b) => (
              <option key={b.bondId} value={b.bondId}>
                {b.name} ({b.currency})
              </option>
            ))}
          </datalist>

          {Object.keys(rowErrors).length > 0 && (
            <FeedbackBanner
              variant="error"
              message="Correct invalid batch items before submitting."
              fieldErrors={rowErrors}
            />
          )}

          <div className="table-scroll" style={{ marginTop: 12 }}>
            <table className="data-table batch-input-table">
              <thead>
                <tr>
                  <th>#</th>
                  <th>Correlation ID</th>
                  <th>Bond ID</th>
                  <th>Valuation Date</th>
                  <th>Market Yield (Decimal)</th>
                  <th>Day-Count</th>
                  <th>Compounding</th>
                  <th>Remove</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row, idx) => (
                  <tr key={row.rowKey}>
                    <td className="mono-num">{idx + 1}</td>
                    <td>
                      <input
                        aria-label={`Row ${idx + 1} Correlation ID`}
                        type="text"
                        value={row.correlationId}
                        onChange={(e) =>
                          updateRow(row.rowKey, { correlationId: e.target.value })
                        }
                      />
                    </td>
                    <td>
                      <input
                        aria-label={`Row ${idx + 1} Bond ID`}
                        type="text"
                        list="catalog-bond-ids"
                        placeholder="Select or type bond ID"
                        value={row.bondId}
                        onChange={(e) =>
                          updateRow(row.rowKey, { bondId: e.target.value })
                        }
                      />
                    </td>
                    <td>
                      <input
                        aria-label={`Row ${idx + 1} Valuation Date`}
                        type="date"
                        value={row.valuationDate}
                        onChange={(e) =>
                          updateRow(row.rowKey, { valuationDate: e.target.value })
                        }
                      />
                    </td>
                    <td>
                      <input
                        aria-label={`Row ${idx + 1} Market Yield`}
                        type="number"
                        step="0.0001"
                        value={row.marketYield}
                        onChange={(e) =>
                          updateRow(row.rowKey, { marketYield: e.target.value })
                        }
                      />
                    </td>
                    <td>
                      <select
                        aria-label={`Row ${idx + 1} Day-Count Convention`}
                        value={row.dayCountConvention}
                        onChange={(e) =>
                          updateRow(row.rowKey, {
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
                    </td>
                    <td>
                      <select
                        aria-label={`Row ${idx + 1} Compounding Convention`}
                        value={row.compoundingConvention}
                        onChange={(e) =>
                          updateRow(row.rowKey, {
                            compoundingConvention: e.target
                              .value as CompoundingConvention,
                          })
                        }
                      >
                        {COMPOUNDING_CONVENTIONS.map((cc) => (
                          <option key={cc} value={cc}>
                            {formatEnumLabel(cc)}
                          </option>
                        ))}
                      </select>
                    </td>
                    <td>
                      <button
                        type="button"
                        className="text-button"
                        disabled={rows.length <= 1 || isExecuting}
                        onClick={() => removeRow(row.rowKey)}
                      >
                        Remove
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="button-row-end" style={{ marginTop: 18 }}>
            <button type="submit" className="primary-button" disabled={isExecuting}>
              {isExecuting ? 'Executing Batch...' : `Execute Batch (${rows.length})`}
            </button>
          </div>
        </form>
      </section>

      {isExecuting && <LoadingState label="Executing batch bond valuations..." />}

      {!isExecuting && response && (
        <section className="card">
          <div className="card-header-row">
            <div>
              <h3 className="card-title">
                Batch Execution Results &mdash; <code>{response.batchId}</code>
              </h3>
              <p className="muted-text" style={{ marginBottom: 0 }}>
                Mode: <strong>{response.executionMode}</strong> &middot; Concurrency:{' '}
                {response.configuredConcurrency} &middot; Queue Capacity:{' '}
                {response.configuredQueueCapacity} &middot; Duration:{' '}
                {response.processingDurationMillis} ms &middot; Persisted:{' '}
                {response.persisted ? 'Yes' : 'No'}
              </p>
            </div>
            <div className="button-row">
              <span className="status-pill status-up">
                <span className="status-dot" />
                <span>{response.successCount} Succeeded</span>
              </span>
              {response.failureCount > 0 && (
                <span className="status-pill status-down">
                  <span className="status-dot" />
                  <span>{response.failureCount} Failed</span>
                </span>
              )}
            </div>
          </div>

          <div className="table-scroll" style={{ marginTop: 16 }}>
            <table className="data-table">
              <thead>
                <tr>
                  <th>#</th>
                  <th>Correlation ID</th>
                  <th>Bond ID</th>
                  <th>Status</th>
                  <th className="num-col">Yield</th>
                  <th className="num-col">Clean Price</th>
                  <th className="num-col">Accrued</th>
                  <th className="num-col">Dirty Price</th>
                  <th>Diagnostics / Action</th>
                </tr>
              </thead>
              <tbody>
                {response.results.map((item, idx) => (
                  <tr
                    key={item.correlationId}
                    className={
                      item.status === 'FAILURE' ? 'row-failure' : undefined
                    }
                  >
                    <td className="mono-num">{idx + 1}</td>
                    <td>
                      <code>{item.correlationId}</code>
                    </td>
                    <td>
                      <code>{item.bondId}</code>
                    </td>
                    <td>
                      <span
                        className={
                          item.status === 'SUCCESS'
                            ? 'badge badge-success'
                            : 'badge badge-failure'
                        }
                      >
                        {item.status}
                      </span>
                    </td>
                    <td className="num-col mono-num">
                      {item.valuation
                        ? formatFractionAsPercent(item.valuation.marketYield, 4)
                        : '—'}
                    </td>
                    <td className="num-col mono-num">
                      {item.valuation
                        ? formatCurrency(item.valuation.cleanPrice, item.valuation.currency)
                        : '—'}
                    </td>
                    <td className="num-col mono-num">
                      {item.valuation
                        ? formatCurrency(
                            item.valuation.accruedInterest,
                            item.valuation.currency
                          )
                        : '—'}
                    </td>
                    <td className="num-col mono-num">
                      {item.valuation
                        ? formatCurrency(item.valuation.dirtyPrice, item.valuation.currency)
                        : '—'}
                    </td>
                    <td>
                      {item.status === 'SUCCESS' && item.valuation ? (
                        <button
                          type="button"
                          className="secondary-button"
                          onClick={() => setInspectedItem(item)}
                        >
                          View Trace
                        </button>
                      ) : (
                        <span className="error-cell">
                          {item.failureType ? `[${item.failureType}] ` : ''}
                          {item.errorMessage ?? 'Item execution failed'}
                        </span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {inspectedItem?.valuation && (
        <ValuationResultPanel valuation={inspectedItem.valuation} />
      )}

      <ConfirmDialog
        open={confirmClearOpen}
        title="Reset Batch Items?"
        description="Remove all configured rows and reset the builder to a single blank item?"
        confirmLabel="Clear Rows"
        onCancel={() => setConfirmClearOpen(false)}
        onConfirm={() => {
          setConfirmClearOpen(false);
          setRows([createDraftRow(1)]);
          setRowErrors({});
        }}
      />
    </div>
  );
}
