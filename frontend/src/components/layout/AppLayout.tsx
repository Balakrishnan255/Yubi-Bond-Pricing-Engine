import type { ReactNode } from 'react';
import { NAV_ITEMS, Sidebar, type NavSectionId } from './Sidebar';

interface AppLayoutProps {
  activeSection: NavSectionId;
  onSelectSection: (section: NavSectionId) => void;
  backendStatusLabel: string;
  backendConnected: boolean | null;
  children: ReactNode;
}

const SECTION_SUBTITLES: Record<NavSectionId, string> = {
  dashboard: 'System connectivity, inventory summary, and live session telemetry',
  bonds: 'Manage catalog fixed-income instruments and contractual conventions',
  'market-data': 'Import validated CSV snapshots and inspect observed market yields',
  pricing: 'Calculate high-precision clean price, accrued interest, dirty price, and traces',
  sensitivity: 'Analyze Macaulay duration, modified duration, DV01, and convexity',
  elasticity: 'Evaluate constant-elasticity demand sensitivity to bond price shifts',
  batches: 'Execute sequential or parallel multi-bond valuation batches',
};

export function AppLayout({
  activeSection,
  onSelectSection,
  backendStatusLabel,
  backendConnected,
  children,
}: AppLayoutProps) {
  const pillClass =
    backendConnected === true
      ? 'status-pill status-up'
      : backendConnected === false
        ? 'status-pill status-down'
        : 'status-pill status-checking';

  const activeNav = NAV_ITEMS.find((item) => item.id === activeSection);

  return (
    <div className="app-shell">
      <Sidebar activeSection={activeSection} onSelectSection={onSelectSection} />

      <div className="app-main">
        <header className="topbar">
          <div>
            <h1 className="topbar-title">{activeNav ? activeNav.label : 'BondX Workspace'}</h1>
            <p className="topbar-subtitle">{SECTION_SUBTITLES[activeSection]}</p>
          </div>
          <div className={pillClass} role="status" aria-live="polite">
            <span className="status-dot" />
            <span>{backendStatusLabel}</span>
          </div>
        </header>

        <main className="page-content">{children}</main>
      </div>
    </div>
  );
}
