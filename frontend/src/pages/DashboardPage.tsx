import { useCallback, useEffect, useState } from 'react';
import { EmptyState } from '../components/common/EmptyState';
import { FeedbackBanner } from '../components/common/FeedbackBanner';
import { LoadingState } from '../components/common/LoadingState';
import type { NavSectionId } from '../components/layout/Sidebar';
import { appConfig } from '../config/env';
import { isRequestAborted } from '../services/apiClient';
import { listBonds } from '../services/bondService';
import { listSnapshots } from '../services/marketDataService';
import type { SessionActivityEntry } from '../types/activity';
import type { HealthStatus } from '../types/health';
import type { MarketDataSnapshotSummaryResponse } from '../types/marketData';
import { formatTimestamp } from '../utils/formatters';

interface DashboardPageProps {
  health: HealthStatus | null;
  healthError: string | null;
  isLoadingHealth: boolean;
  onRefreshHealth: () => void;
  onNavigate: (section: NavSectionId) => void;
  recentActivity: SessionActivityEntry[];
}

export function DashboardPage({
  health,
  healthError,
  isLoadingHealth,
  onRefreshHealth,
  onNavigate,
  recentActivity,
}: DashboardPageProps) {
  const [totalBonds, setTotalBonds] = useState<number | null>(null);
  const [totalSnapshots, setTotalSnapshots] = useState<number | null>(null);
  const [recentSnapshots, setRecentSnapshots] = useState<
    MarketDataSnapshotSummaryResponse[]
  >([]);
  const [isLoadingMetrics, setIsLoadingMetrics] = useState(true);
  const [metricsError, setMetricsError] = useState<string | null>(null);

  const loadDashboardMetrics = useCallback(async (signal?: AbortSignal) => {
    setIsLoadingMetrics(true);
    setMetricsError(null);
    try {
      const [bondsPage, snapshotsPage] = await Promise.all([
        listBonds({ page: 0, size: 1 }, signal),
        listSnapshots(0, 5, signal),
      ]);
      setTotalBonds(bondsPage.totalElements);
      setTotalSnapshots(snapshotsPage.totalElements);
      setRecentSnapshots(snapshotsPage.content);
    } catch (error) {
      if (isRequestAborted(error)) {
        return;
      }
      setTotalBonds(null);
      setTotalSnapshots(null);
      setRecentSnapshots([]);
      setMetricsError(
        error instanceof Error ? error.message : 'Unable to load catalog telemetry.'
      );
    } finally {
      setIsLoadingMetrics(false);
    }
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    void loadDashboardMetrics(controller.signal);
    return () => controller.abort();
  }, [loadDashboardMetrics]);

  function handleRefreshAll() {
    onRefreshHealth();
    void loadDashboardMetrics();
  }

  return (
    <div className="page-stack">
      {metricsError && <FeedbackBanner variant="error" message={metricsError} />}

      <div className="kpi-grid">
        <section className="card">
          <div className="kpi-label">Backend Engine Health</div>
          <div className="kpi-value">
            {isLoadingHealth ? 'Checking...' : health ? health.status : 'UNAVAILABLE'}
          </div>
          <div className="kpi-caption">
            {health
              ? `Service: ${health.application}`
              : healthError ?? 'Check backend availability'}
          </div>
        </section>

        <section className="card">
          <div className="kpi-label">Catalog Bonds</div>
          <div className="kpi-value mono-num">
            {isLoadingMetrics ? '—' : totalBonds ?? '—'}
          </div>
          <div className="kpi-caption">
            Persisted instruments from <code>GET /api/v1/bonds</code>
          </div>
        </section>

        <section className="card">
          <div className="kpi-label">Market Data Snapshots</div>
          <div className="kpi-value mono-num">
            {isLoadingMetrics ? '—' : totalSnapshots ?? '—'}
          </div>
          <div className="kpi-caption">
            Immutable CSV imports from <code>GET /api/v1/market-data/snapshots</code>
          </div>
        </section>

        <section className="card">
          <div className="kpi-label">Session Engine Runs</div>
          <div className="kpi-value mono-num">{recentActivity.length}</div>
          <div className="kpi-caption">
            Valuations, risk &amp; batch calls completed in this session
          </div>
        </section>
      </div>

      <div className="dashboard-grid">
        <section className="card">
          <div className="card-header-row">
            <h2 className="card-title">API Connectivity</h2>
            <button
              type="button"
              className="secondary-button"
              onClick={handleRefreshAll}
              disabled={isLoadingHealth || isLoadingMetrics}
            >
              {isLoadingHealth || isLoadingMetrics ? 'Refreshing...' : 'Refresh Telemetry'}
            </button>
          </div>

          <dl className="kv-list">
            <div className="kv-row">
              <dt>Configured API URL</dt>
              <dd>
                <code>{appConfig.apiBaseUrl || 'Same-origin (/api)'}</code>
              </dd>
            </div>
            <div className="kv-row">
              <dt>Health Endpoint</dt>
              <dd>
                <code>GET /api/v1/health</code>
              </dd>
            </div>
            <div className="kv-row">
              <dt>Status</dt>
              <dd>
                {isLoadingHealth
                  ? 'Checking...'
                  : health
                    ? health.status
                    : `Unavailable (${healthError ?? 'connection error'})`}
              </dd>
            </div>
            <div className="kv-row">
              <dt>Application</dt>
              <dd>{health ? health.application : '—'}</dd>
            </div>
          </dl>
        </section>

        <section className="card">
          <h2 className="card-title">Quick Navigation</h2>
          <p className="muted-text">
            Launch any BondX workflow directly. Every calculation executes against the live
            Spring Boot financial engine.
          </p>
          <div className="quick-nav-grid">
            <button
              type="button"
              className="secondary-button quick-nav-btn"
              onClick={() => onNavigate('bonds')}
            >
              Manage Bond Catalog &rarr;
            </button>
            <button
              type="button"
              className="secondary-button quick-nav-btn"
              onClick={() => onNavigate('market-data')}
            >
              Import Market Data &rarr;
            </button>
            <button
              type="button"
              className="primary-button quick-nav-btn"
              onClick={() => onNavigate('pricing')}
            >
              Value a Bond &rarr;
            </button>
            <button
              type="button"
              className="secondary-button quick-nav-btn"
              onClick={() => onNavigate('sensitivity')}
            >
              Yield Sensitivity &rarr;
            </button>
            <button
              type="button"
              className="secondary-button quick-nav-btn"
              onClick={() => onNavigate('elasticity')}
            >
              Price Elasticity &rarr;
            </button>
            <button
              type="button"
              className="secondary-button quick-nav-btn"
              onClick={() => onNavigate('batches')}
            >
              Execute Batch &rarr;
            </button>
          </div>
        </section>
      </div>

      <div className="dashboard-grid">
        <section className="card">
          <div className="card-header-row">
            <h2 className="card-title">Recent Market-Data Snapshots</h2>
            <button
              type="button"
              className="text-button"
              onClick={() => onNavigate('market-data')}
            >
              View All
            </button>
          </div>

          {isLoadingMetrics ? (
            <LoadingState label="Loading snapshots..." />
          ) : recentSnapshots.length === 0 ? (
            <EmptyState
              title="No Market Snapshots Imported"
              description="Import a CSV snapshot to quote market yields by snapshot observation ID."
              action={
                <button
                  type="button"
                  className="secondary-button"
                  onClick={() => onNavigate('market-data')}
                >
                  Import CSV
                </button>
              }
            />
          ) : (
            <div className="table-scroll">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Source File</th>
                    <th className="num-col">Rows</th>
                    <th>Imported At</th>
                  </tr>
                </thead>
                <tbody>
                  {recentSnapshots.map((snap) => (
                    <tr key={snap.snapshotId}>
                      <td>
                        <code>{snap.sourceFile}</code>
                      </td>
                      <td className="num-col mono-num">{snap.observationCount}</td>
                      <td>{formatTimestamp(snap.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>

        <section className="card">
          <h2 className="card-title">Recent Valuation &amp; Analytics Activity</h2>
          <p className="muted-text">
            Live record of valuation, sensitivity, elasticity, and batch responses returned
            during this browser session. Historical database valuation listing is not exposed by
            the current backend REST contract.
          </p>

          {recentActivity.length === 0 ? (
            <EmptyState
              title="No Valuations Run in This Session"
              description="Run a single valuation, risk calculation, or batch execution to inspect live outcomes here."
              action={
                <button
                  type="button"
                  className="primary-button"
                  onClick={() => onNavigate('pricing')}
                >
                  Run Valuation
                </button>
              }
            />
          ) : (
            <div className="table-scroll">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Type</th>
                    <th>Reference</th>
                    <th>Summary</th>
                    <th>Time</th>
                  </tr>
                </thead>
                <tbody>
                  {recentActivity.map((item) => (
                    <tr key={item.id}>
                      <td>
                        <span className="pill-badge">{item.kind}</span>
                      </td>
                      <td>
                        <code>{item.reference}</code>
                      </td>
                      <td>{item.summary}</td>
                      <td>{formatTimestamp(item.timestamp)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
