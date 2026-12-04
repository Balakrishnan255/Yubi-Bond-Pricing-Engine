import { useCallback, useEffect, useState } from 'react';
import { AppLayout } from './components/layout/AppLayout';
import { NAV_ITEMS, type NavSectionId } from './components/layout/Sidebar';
import { BatchPage } from './pages/BatchPage';
import { BondsPage } from './pages/BondsPage';
import { DashboardPage } from './pages/DashboardPage';
import { ElasticityPage } from './pages/ElasticityPage';
import { MarketDataPage } from './pages/MarketDataPage';
import { PricingPage } from './pages/PricingPage';
import { SensitivityPage } from './pages/SensitivityPage';
import { isRequestAborted } from './services/apiClient';
import { fetchBackendHealth } from './services/healthService';
import type { SessionActivityEntry } from './types/activity';
import type { HealthStatus } from './types/health';
import { formatCurrency, formatDecimal } from './utils/formatters';

const VALID_SECTIONS = new Set<string>(NAV_ITEMS.map((item) => item.id));

function readSectionFromHash(): NavSectionId {
  const raw = window.location.hash.replace(/^#\/?/, '').trim();
  return VALID_SECTIONS.has(raw) ? (raw as NavSectionId) : 'dashboard';
}

export function App() {
  const [activeSection, setActiveSection] = useState<NavSectionId>(readSectionFromHash);
  const [health, setHealth] = useState<HealthStatus | null>(null);
  const [healthError, setHealthError] = useState<string | null>(null);
  const [isLoadingHealth, setIsLoadingHealth] = useState<boolean>(true);
  const [valuationTargetBondId, setValuationTargetBondId] = useState<string | null>(null);
  const [recentActivity, setRecentActivity] = useState<SessionActivityEntry[]>([]);

  const navigateTo = useCallback((section: NavSectionId) => {
    setActiveSection(section);
    const nextHash = `#/${section}`;
    if (window.location.hash !== nextHash) {
      window.location.hash = nextHash;
    }
  }, []);

  useEffect(() => {
    function handleHashChange() {
      setActiveSection(readSectionFromHash());
    }
    window.addEventListener('hashchange', handleHashChange);
    return () => window.removeEventListener('hashchange', handleHashChange);
  }, []);

  const loadHealth = useCallback(async (signal?: AbortSignal) => {
    setIsLoadingHealth(true);
    setHealthError(null);
    try {
      const response = await fetchBackendHealth(signal);
      setHealth(response);
    } catch (error) {
      if (isRequestAborted(error)) {
        return;
      }
      setHealth(null);
      setHealthError(
        error instanceof Error ? error.message : 'Unable to reach backend API'
      );
    } finally {
      setIsLoadingHealth(false);
    }
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    void loadHealth(controller.signal);
    return () => controller.abort();
  }, [loadHealth]);

  const appendActivity = useCallback((entry: SessionActivityEntry) => {
    setRecentActivity((prev) => [entry, ...prev].slice(0, 12));
  }, []);

  const backendConnected = isLoadingHealth ? null : health !== null;
  const backendStatusLabel = isLoadingHealth
    ? 'Backend: Checking'
    : health
      ? `Backend: ${health.status}`
      : 'Backend: Unreachable';

  return (
    <AppLayout
      activeSection={activeSection}
      onSelectSection={navigateTo}
      backendStatusLabel={backendStatusLabel}
      backendConnected={backendConnected}
    >
      {activeSection === 'dashboard' && (
        <DashboardPage
          health={health}
          healthError={healthError}
          isLoadingHealth={isLoadingHealth}
          onRefreshHealth={() => void loadHealth()}
          onNavigate={navigateTo}
          recentActivity={recentActivity}
        />
      )}

      {activeSection === 'bonds' && (
        <BondsPage
          onNavigateToValuation={(bondId) => {
            setValuationTargetBondId(bondId);
            navigateTo('pricing');
          }}
        />
      )}

      {activeSection === 'market-data' && <MarketDataPage />}

      {activeSection === 'pricing' && (
        <PricingPage
          initialBondId={valuationTargetBondId}
          onValuationCompleted={(res) =>
            appendActivity({
              id: `${Date.now()}-${res.bondId}`,
              kind: 'VALUATION',
              timestamp: new Date().toISOString(),
              reference: res.bondId,
              summary: `Clean ${formatCurrency(res.cleanPrice, res.currency)} / Dirty ${formatCurrency(res.dirtyPrice, res.currency)}`,
              persisted: res.valuationRecordId !== null,
            })
          }
        />
      )}

      {activeSection === 'sensitivity' && (
        <SensitivityPage
          onSensitivityCompleted={(res) =>
            appendActivity({
              id: `${Date.now()}-${res.bondId}-sens`,
              kind: 'SENSITIVITY',
              timestamp: new Date().toISOString(),
              reference: res.bondId,
              summary: `ModDur ${formatDecimal(res.modifiedDuration, 2, 4)} / DV01 ${formatDecimal(res.dv01, 2, 4)}`,
              persisted: false,
            })
          }
        />
      )}

      {activeSection === 'elasticity' && (
        <ElasticityPage
          onElasticityCompleted={(res) =>
            appendActivity({
              id: `${Date.now()}-elast`,
              kind: 'ELASTICITY',
              timestamp: new Date().toISOString(),
              reference: res.elasticityRegime,
              summary: `Est Demand ${formatDecimal(res.estimatedDemandQuantity, 2, 2)} (E=${res.elasticityCoefficient})`,
              persisted: false,
            })
          }
        />
      )}

      {activeSection === 'batches' && (
        <BatchPage
          onBatchCompleted={(res) =>
            appendActivity({
              id: res.batchId,
              kind: 'BATCH',
              timestamp: res.completedAt || new Date().toISOString(),
              reference: `${res.batchId.slice(0, 8)}...`,
              summary: `${res.successCount}/${res.totalCount} succeeded (${res.processingDurationMillis} ms)`,
              persisted: res.persisted,
            })
          }
        />
      )}
    </AppLayout>
  );
}

export default App;
