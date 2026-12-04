import { appConfig } from '../config/env';
import type { NavSectionId } from '../components/layout/Sidebar';
import type { HealthStatus } from '../types/health';

interface DashboardPageProps {
  activeSection: NavSectionId;
  health: HealthStatus | null;
  healthError: string | null;
  isLoadingHealth: boolean;
  onRefreshHealth: () => void;
}

const MODULE_STATUS_ROWS = [
  { module: 'Backend Foundation', state: 'Initialized (Spring Boot + Maven + Java 21)' },
  { module: 'Frontend Foundation', state: 'Initialized (React + Vite + TypeScript)' },
  { module: 'Day-Count & Cash Flows', state: 'Pending implementation' },
  { module: 'Pricing, Yield & Sensitivities', state: 'Pending implementation' },
  { module: 'PostgreSQL Persistence', state: 'Pending configuration' },
];

export function DashboardPage({
  activeSection,
  health,
  healthError,
  isLoadingHealth,
  onRefreshHealth,
}: DashboardPageProps) {
  if (activeSection !== 'dashboard') {
    return (
      <section className="card">
        <h2 className="card-title">Module Not Yet Implemented</h2>
        <p className="muted-text">
          This section is a Phase 1 navigation placeholder. Financial domain models and
          calculations will be implemented in subsequent phases.
        </p>
      </section>
    );
  }

  return (
    <div className="dashboard-grid">
      <section className="card">
        <div className="card-header-row">
          <h2 className="card-title">Backend Health Check</h2>
          <button
            type="button"
            className="secondary-button"
            onClick={onRefreshHealth}
            disabled={isLoadingHealth}
          >
            {isLoadingHealth ? 'Checking...' : 'Refresh'}
          </button>
        </div>

        <dl className="kv-list">
          <div className="kv-row">
            <dt>Configured API URL</dt>
            <dd>
              <code>{appConfig.apiBaseUrl}</code>
            </dd>
          </div>
          <div className="kv-row">
            <dt>Endpoint</dt>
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
        <h2 className="card-title">Foundation Readiness</h2>
        <p className="muted-text">
          Phase 1 establishes the application shell and API connectivity. No financial
          calculations or synthetic market prices are present.
        </p>
        <ul className="status-list">
          {MODULE_STATUS_ROWS.map((row) => (
            <li key={row.module} className="status-list-item">
              <span className="status-module">{row.module}</span>
              <span className="status-detail">{row.state}</span>
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}
