import { useCallback, useEffect, useRef, useState } from 'react';
import { EmptyState } from '../components/common/EmptyState';
import { FeedbackBanner } from '../components/common/FeedbackBanner';
import { LoadingState } from '../components/common/LoadingState';
import { PaginationControls } from '../components/common/PaginationControls';
import { MarketDataImportForm } from '../features/market-data/MarketDataImportForm';
import { ApiClientError, isRequestAborted } from '../services/apiClient';
import {
  getSnapshot,
  importMarketDataFile,
  importMarketDataJson,
  listSnapshots,
} from '../services/marketDataService';
import type { PagedResponse } from '../types/common';
import type {
  MarketDataSnapshotResponse,
  MarketDataSnapshotSummaryResponse,
} from '../types/marketData';
import { formatFractionAsPercent, formatTimestamp } from '../utils/formatters';

export function MarketDataPage() {
  const [snapshotsPage, setSnapshotsPage] =
    useState<PagedResponse<MarketDataSnapshotSummaryResponse> | null>(null);
  const [page, setPage] = useState(0);
  const [size] = useState(10);
  const [isLoadingList, setIsLoadingList] = useState(true);
  const [listError, setListError] = useState<string | null>(null);

  const [selectedSnapshot, setSelectedSnapshot] =
    useState<MarketDataSnapshotResponse | null>(null);
  const [isLoadingDetail, setIsLoadingDetail] = useState(false);

  const [isImporting, setIsImporting] = useState(false);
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

  const loadSnapshots = useCallback(
    async (signal?: AbortSignal) => {
      setIsLoadingList(true);
      setListError(null);
      try {
        const result = await listSnapshots(page, size, signal);
        setSnapshotsPage(result);
      } catch (error) {
        if (isRequestAborted(error)) {
          return;
        }
        setListError(
          error instanceof Error ? error.message : 'Unable to fetch snapshots.'
        );
      } finally {
        setIsLoadingList(false);
      }
    },
    [page, size]
  );

  useEffect(() => {
    const controller = new AbortController();
    void loadSnapshots(controller.signal);
    return () => controller.abort();
  }, [loadSnapshots]);

  async function handleInspectSnapshot(snapshotId: string) {
    inspectControllerRef.current?.abort();
    const controller = new AbortController();
    inspectControllerRef.current = controller;
    const requestSeq = ++inspectSeqRef.current;

    setIsLoadingDetail(true);
    try {
      const detail = await getSnapshot(snapshotId, controller.signal);
      if (!mountedRef.current || requestSeq !== inspectSeqRef.current) {
        return;
      }
      setSelectedSnapshot(detail);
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
        message: apiErr?.message ?? 'Unable to load snapshot details.',
        fieldErrors: apiErr?.fieldErrors,
      });
    } finally {
      if (mountedRef.current && requestSeq === inspectSeqRef.current) {
        setIsLoadingDetail(false);
      }
    }
  }

  async function runImport(action: () => Promise<MarketDataSnapshotResponse>) {
    if (isImporting) {
      return;
    }
    inspectControllerRef.current?.abort();
    inspectSeqRef.current += 1;
    setIsImporting(true);
    setFeedback(null);
    try {
      const imported = await action();
      setSelectedSnapshot(imported);
      setFeedback({
        variant: 'success',
        message: `Imported snapshot "${imported.snapshotId}" (${imported.observationCount} observation${imported.observationCount === 1 ? '' : 's'}).`,
      });
      setPage(0);
      await loadSnapshots();
    } catch (error) {
      const apiErr = error instanceof ApiClientError ? error : null;
      setFeedback({
        variant: 'error',
        message: apiErr?.message ?? 'Market data import failed.',
        fieldErrors: apiErr?.fieldErrors,
      });
    } finally {
      setIsImporting(false);
    }
  }

  const distinctCurrencies = selectedSnapshot
    ? Array.from(new Set(selectedSnapshot.observations.map((o) => o.currency)))
    : [];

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
        <h2 className="card-title">Import Market Data Snapshot</h2>
        <MarketDataImportForm
          isImporting={isImporting}
          onImportFile={(file) => runImport(() => importMarketDataFile(file))}
          onImportJson={(sourceFile, csvContent) =>
            runImport(() => importMarketDataJson({ sourceFile, csvContent }))
          }
        />
      </section>

      <section className="card">
        <div className="card-header-row">
          <h2 className="card-title">Imported Snapshots</h2>
          <button
            type="button"
            className="secondary-button"
            disabled={isLoadingList}
            onClick={() => void loadSnapshots()}
          >
            Refresh
          </button>
        </div>

        {listError && <FeedbackBanner variant="error" message={listError} />}

        {isLoadingList ? (
          <LoadingState label="Loading market-data snapshots..." />
        ) : !snapshotsPage || snapshotsPage.content.length === 0 ? (
          <EmptyState
            title="No Snapshots Imported Yet"
            description="Upload a CSV file or submit raw CSV content above to create an immutable market-data snapshot."
          />
        ) : (
          <>
            <div className="table-scroll">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Snapshot ID</th>
                    <th>Source File</th>
                    <th>Imported At</th>
                    <th className="num-col">Observations</th>
                    <th>Content Hash (SHA-256)</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {snapshotsPage.content.map((snap) => (
                    <tr
                      key={snap.snapshotId}
                      className={
                        selectedSnapshot?.snapshotId === snap.snapshotId
                          ? 'row-selected'
                          : undefined
                      }
                    >
                      <td>
                        <code>{snap.snapshotId}</code>
                      </td>
                      <td>{snap.sourceFile}</td>
                      <td>{formatTimestamp(snap.createdAt)}</td>
                      <td className="num-col mono-num">{snap.observationCount}</td>
                      <td>
                        <code title={snap.contentHash}>
                          {snap.contentHash.slice(0, 16)}...
                        </code>
                      </td>
                      <td>
                        <button
                          type="button"
                          className="secondary-button"
                          onClick={() => void handleInspectSnapshot(snap.snapshotId)}
                        >
                          Inspect
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <PaginationControls
              page={snapshotsPage.page}
              size={snapshotsPage.size}
              totalElements={snapshotsPage.totalElements}
              totalPages={snapshotsPage.totalPages}
              last={snapshotsPage.last}
              onPageChange={setPage}
            />
          </>
        )}
      </section>

      {isLoadingDetail && <LoadingState label="Loading snapshot observations..." />}

      {!isLoadingDetail && selectedSnapshot && (
        <section className="card">
          <div className="card-header-row">
            <div>
              <h3 className="card-title">Snapshot Details</h3>
              <p className="muted-text" style={{ marginBottom: 0 }}>
                <code>{selectedSnapshot.snapshotId}</code>
              </p>
            </div>
          </div>

          <dl className="kv-grid" style={{ marginTop: 14 }}>
            <div className="kv-box">
              <dt>Source File</dt>
              <dd>{selectedSnapshot.sourceFile}</dd>
            </div>
            <div className="kv-box">
              <dt>Imported At</dt>
              <dd>{formatTimestamp(selectedSnapshot.createdAt)}</dd>
            </div>
            <div className="kv-box">
              <dt>Currencies</dt>
              <dd>
                {distinctCurrencies.length > 0 ? distinctCurrencies.join(', ') : '—'}
              </dd>
            </div>
            <div className="kv-box">
              <dt>Observations / Dates</dt>
              <dd>
                {selectedSnapshot.observationCount} rows &middot;{' '}
                {selectedSnapshot.observationDates.join(', ') || '—'}
              </dd>
            </div>
            <div className="kv-box kv-box-wide">
              <dt>SHA-256 Content Hash</dt>
              <dd>
                <code style={{ wordBreak: 'break-all' }}>
                  {selectedSnapshot.contentHash}
                </code>
              </dd>
            </div>
          </dl>

          {selectedSnapshot.observations.length > 0 && (
            <div className="table-scroll" style={{ marginTop: 18 }}>
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Observation ID</th>
                    <th>Observation Date</th>
                    <th>Instrument Ref</th>
                    <th>Currency</th>
                    <th>Tenor</th>
                    <th>Maturity Date</th>
                    <th className="num-col">Yield (Decimal / %)</th>
                  </tr>
                </thead>
                <tbody>
                  {selectedSnapshot.observations.map((obs) => (
                    <tr key={obs.observationId}>
                      <td>
                        <code>{obs.observationId}</code>
                      </td>
                      <td className="mono-num">{obs.observationDate}</td>
                      <td>{obs.instrumentReference}</td>
                      <td>{obs.currency}</td>
                      <td>{obs.tenor ?? '—'}</td>
                      <td className="mono-num">{obs.maturityDate ?? '—'}</td>
                      <td className="num-col mono-num">
                        {obs.yield} ({formatFractionAsPercent(obs.yield, 4)})
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}
    </div>
  );
}
