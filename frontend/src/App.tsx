import { useCallback, useEffect, useState } from 'react';
import { AppLayout } from './components/layout/AppLayout';
import type { NavSectionId } from './components/layout/Sidebar';
import { DashboardPage } from './pages/DashboardPage';
import { fetchBackendHealth } from './services/healthService';
import type { HealthStatus } from './types/health';

export function App() {
  const [activeSection, setActiveSection] = useState<NavSectionId>('dashboard');
  const [health, setHealth] = useState<HealthStatus | null>(null);
  const [healthError, setHealthError] = useState<string | null>(null);
  const [isLoadingHealth, setIsLoadingHealth] = useState<boolean>(true);

  const loadHealth = useCallback(async (signal?: AbortSignal) => {
    setIsLoadingHealth(true);
    setHealthError(null);
    try {
      const response = await fetchBackendHealth(signal);
      setHealth(response);
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') {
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

  const backendConnected = isLoadingHealth ? null : health !== null;
  const backendStatusLabel = isLoadingHealth
    ? 'Backend: Checking'
    : health
      ? `Backend: ${health.status}`
      : 'Backend: Unreachable';

  return (
    <AppLayout
      activeSection={activeSection}
      onSelectSection={setActiveSection}
      backendStatusLabel={backendStatusLabel}
      backendConnected={backendConnected}
    >
      <DashboardPage
        activeSection={activeSection}
        health={health}
        healthError={healthError}
        isLoadingHealth={isLoadingHealth}
        onRefreshHealth={() => void loadHealth()}
      />
    </AppLayout>
  );
}

export default App;
