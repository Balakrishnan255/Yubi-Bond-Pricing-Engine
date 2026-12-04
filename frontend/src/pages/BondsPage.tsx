import { useCallback, useEffect, useRef, useState } from 'react';
import { EmptyState } from '../components/common/EmptyState';
import { FeedbackBanner } from '../components/common/FeedbackBanner';
import { LoadingState } from '../components/common/LoadingState';
import { PaginationControls } from '../components/common/PaginationControls';
import { BondDetailsPanel } from '../features/bonds/BondDetailsPanel';
import { BondForm } from '../features/bonds/BondForm';
import { ApiClientError, isRequestAborted } from '../services/apiClient';
import { createBond, getBond, listBonds, updateBond } from '../services/bondService';
import type {
  BondResponse,
  BondSummaryResponse,
  CreateBondRequest,
  UpdateBondRequest,
} from '../types/bond';
import type { PagedResponse } from '../types/common';
import {
  formatCurrency,
  formatEnumLabel,
  formatFractionAsPercent,
} from '../utils/formatters';

interface BondsPageProps {
  onNavigateToValuation?: (bondId: string) => void;
}

export function BondsPage({ onNavigateToValuation }: BondsPageProps) {
  const [bondsPage, setBondsPage] = useState<PagedResponse<BondSummaryResponse> | null>(null);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(10);
  const [currencyFilter, setCurrencyFilter] = useState('');
  const [issuerFilter, setIssuerFilter] = useState('');
  const [appliedFilters, setAppliedFilters] = useState({ currency: '', issuer: '' });

  const [isLoadingList, setIsLoadingList] = useState(true);
  const [listError, setListError] = useState<string | null>(null);

  const [selectedBond, setSelectedBond] = useState<BondResponse | null>(null);
  const [isLoadingDetail, setIsLoadingDetail] = useState(false);
  const [panelMode, setPanelMode] = useState<'none' | 'view' | 'create' | 'edit'>('none');

  const [isSubmitting, setIsSubmitting] = useState(false);
  const [feedback, setFeedback] = useState<{
    variant: 'success' | 'error';
    message: string;
    fieldErrors?: Record<string, string>;
  } | null>(null);

  const inspectControllerRef = useRef<AbortController | null>(null);
  const inspectSeqRef = useRef(0);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      inspectControllerRef.current?.abort();
    };
  }, []);

  const fetchList = useCallback(
    async (signal?: AbortSignal) => {
      setIsLoadingList(true);
      setListError(null);
      try {
        const result = await listBonds(
          {
            currency: appliedFilters.currency,
            issuer: appliedFilters.issuer,
            page,
            size,
          },
          signal
        );
        setBondsPage(result);
      } catch (error) {
        if (isRequestAborted(error)) {
          return;
        }
        setListError(
          error instanceof Error ? error.message : 'Unable to load bond catalog.'
        );
      } finally {
        setIsLoadingList(false);
      }
    },
    [appliedFilters.currency, appliedFilters.issuer, page, size]
  );

  useEffect(() => {
    const controller = new AbortController();
    void fetchList(controller.signal);
    return () => controller.abort();
  }, [fetchList]);

  async function handleSelectBond(bondId: string, nextMode: 'view' | 'edit' = 'view') {
    inspectControllerRef.current?.abort();
    const controller = new AbortController();
    inspectControllerRef.current = controller;
    const requestSeq = ++inspectSeqRef.current;

    setIsLoadingDetail(true);
    setFeedback(null);
    try {
      const detail = await getBond(bondId, controller.signal);
      if (!mountedRef.current || requestSeq !== inspectSeqRef.current) {
        return;
      }
      setSelectedBond(detail);
      setPanelMode(nextMode);
    } catch (error) {
      if (
        !mountedRef.current ||
        requestSeq !== inspectSeqRef.current ||
        isRequestAborted(error)
      ) {
        return;
      }
      const apiErr = error instanceof ApiClientError ? error : null;
      setFeedback({
        variant: 'error',
        message: apiErr?.message ?? 'Unable to load bond details.',
        fieldErrors: apiErr?.fieldErrors,
      });
    } finally {
      if (mountedRef.current && requestSeq === inspectSeqRef.current) {
        setIsLoadingDetail(false);
      }
    }
  }

  async function handleCreateBond(request: CreateBondRequest) {
    inspectControllerRef.current?.abort();
    inspectSeqRef.current += 1;
    setIsSubmitting(true);
    setFeedback(null);
    try {
      const created = await createBond(request);
      setSelectedBond(created);
      setPanelMode('view');
      setFeedback({
        variant: 'success',
        message: `Bond "${created.bondId}" created successfully.`,
      });
      await fetchList();
    } catch (error) {
      const apiErr = error instanceof ApiClientError ? error : null;
      setFeedback({
        variant: 'error',
        message: apiErr?.message ?? 'Failed to create bond.',
        fieldErrors: apiErr?.fieldErrors,
      });
    } finally {
      setIsSubmitting(false);
    }
  }

  async function handleUpdateBond(bondId: string, request: UpdateBondRequest) {
    inspectControllerRef.current?.abort();
    inspectSeqRef.current += 1;
    setIsSubmitting(true);
    setFeedback(null);
    try {
      const updated = await updateBond(bondId, request);
      setSelectedBond(updated);
      setPanelMode('view');
      setFeedback({
        variant: 'success',
        message: `Bond "${updated.bondId}" updated successfully.`,
      });
      await fetchList();
    } catch (error) {
      const apiErr = error instanceof ApiClientError ? error : null;
      setFeedback({
        variant: 'error',
        message: apiErr?.message ?? 'Failed to update bond.',
        fieldErrors: apiErr?.fieldErrors,
      });
    } finally {
      setIsSubmitting(false);
    }
  }

  function applyFilters() {
    setPage(0);
    setAppliedFilters({
      currency: currencyFilter.trim().toUpperCase(),
      issuer: issuerFilter.trim(),
    });
  }

  function resetFilters() {
    setCurrencyFilter('');
    setIssuerFilter('');
    setPage(0);
    setAppliedFilters({ currency: '', issuer: '' });
  }

  return (
    <div className="page-stack">
      {feedback && (
        <FeedbackBanner
          variant={feedback.variant}
          message={feedback.message}
          fieldErrors={feedback.fieldErrors}
          onDismiss={() => setFeedback(null)}
        />
      )}

      <section className="card">
        <div className="card-header-row">
          <div>
            <h2 className="card-title">Catalog Instruments</h2>
            <p className="muted-text" style={{ marginBottom: 0 }}>
              Search, inspect, create, and maintain catalog bonds used by pricing and risk engines.
            </p>
          </div>
          <button
            type="button"
            className="primary-button"
            onClick={() => {
              setSelectedBond(null);
              setFeedback(null);
              setPanelMode('create');
            }}
          >
            + Create Bond
          </button>
        </div>

        <div className="filter-bar">
          <div className="filter-field">
            <label htmlFor="filter-currency">Currency (ISO)</label>
            <input
              id="filter-currency"
              type="text"
              maxLength={3}
              placeholder="e.g. USD"
              value={currencyFilter}
              onChange={(e) => setCurrencyFilter(e.target.value.toUpperCase())}
            />
          </div>

          <div className="filter-field">
            <label htmlFor="filter-issuer">Issuer Contains</label>
            <input
              id="filter-issuer"
              type="text"
              placeholder="e.g. Treasury"
              value={issuerFilter}
              onChange={(e) => setIssuerFilter(e.target.value)}
            />
          </div>

          <div className="filter-field">
            <label htmlFor="filter-size">Page Size</label>
            <select
              id="filter-size"
              value={size}
              onChange={(e) => {
                setSize(Number(e.target.value));
                setPage(0);
              }}
            >
              <option value={10}>10 rows</option>
              <option value={20}>20 rows</option>
              <option value={50}>50 rows</option>
            </select>
          </div>

          <div className="filter-actions">
            <button type="button" className="secondary-button" onClick={applyFilters}>
              Apply Filters
            </button>
            <button type="button" className="text-button" onClick={resetFilters}>
              Reset
            </button>
          </div>
        </div>

        {listError && <FeedbackBanner variant="error" message={listError} />}

        {isLoadingList ? (
          <LoadingState label="Loading catalog bonds..." />
        ) : !bondsPage || bondsPage.content.length === 0 ? (
          <EmptyState
            title="No Bonds Found"
            description="No catalog bonds matched your filters, or the catalog is empty."
            action={
              <button
                type="button"
                className="primary-button"
                onClick={() => {
                  setSelectedBond(null);
                  setPanelMode('create');
                }}
              >
                Create First Bond
              </button>
            }
          />
        ) : (
          <>
            <div className="table-scroll">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Bond ID</th>
                    <th>Name</th>
                    <th>Issuer</th>
                    <th>Currency</th>
                    <th className="num-col">Face Value</th>
                    <th className="num-col">Coupon</th>
                    <th>Frequency</th>
                    <th>Maturity</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {bondsPage.content.map((row) => (
                    <tr
                      key={row.bondId}
                      className={
                        selectedBond?.bondId === row.bondId ? 'row-selected' : undefined
                      }
                    >
                      <td>
                        <code>{row.bondId}</code>
                      </td>
                      <td>{row.name}</td>
                      <td>{row.issuer}</td>
                      <td>{row.currency}</td>
                      <td className="num-col mono-num">
                        {formatCurrency(row.faceValue, row.currency)}
                      </td>
                      <td className="num-col mono-num">
                        {formatFractionAsPercent(row.couponRate, 3)}
                      </td>
                      <td>{formatEnumLabel(row.couponFrequency)}</td>
                      <td className="mono-num">{row.maturityDate}</td>
                      <td>
                        <div className="table-actions">
                          <button
                            type="button"
                            className="secondary-button"
                            onClick={() => void handleSelectBond(row.bondId, 'view')}
                          >
                            Inspect
                          </button>
                          <button
                            type="button"
                            className="text-button"
                            onClick={() => void handleSelectBond(row.bondId, 'edit')}
                          >
                            Edit
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <PaginationControls
              page={bondsPage.page}
              size={bondsPage.size}
              totalElements={bondsPage.totalElements}
              totalPages={bondsPage.totalPages}
              last={bondsPage.last}
              onPageChange={setPage}
            />
          </>
        )}
      </section>

      {isLoadingDetail && <LoadingState label="Loading bond details..." />}

      {!isLoadingDetail && panelMode === 'view' && selectedBond && (
        <BondDetailsPanel
          bond={selectedBond}
          onEdit={() => setPanelMode('edit')}
          onPriceBond={onNavigateToValuation}
        />
      )}

      {!isLoadingDetail && (panelMode === 'create' || panelMode === 'edit') && (
        <section className="card">
          <div className="card-header-row">
            <h3 className="card-title">
              {panelMode === 'create'
                ? 'Create New Bond'
                : `Update Bond: ${selectedBond?.bondId ?? ''}`}
            </h3>
          </div>
          <BondForm
            mode={panelMode}
            initialBond={panelMode === 'edit' ? selectedBond : null}
            isSubmitting={isSubmitting}
            serverFieldErrors={feedback?.variant === 'error' ? feedback.fieldErrors : {}}
            onCreate={handleCreateBond}
            onUpdate={handleUpdateBond}
            onCancel={() =>
              setPanelMode(selectedBond ? 'view' : 'none')
            }
          />
        </section>
      )}
    </div>
  );
}
