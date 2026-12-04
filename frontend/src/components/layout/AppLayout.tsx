import type { ReactNode } from 'react';
import { Sidebar, type NavSectionId } from './Sidebar';

interface AppLayoutProps {
  activeSection: NavSectionId;
  onSelectSection: (section: NavSectionId) => void;
  backendStatusLabel: string;
  backendConnected: boolean | null;
  children: ReactNode;
}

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

  return (
    <div className="app-shell">
      <Sidebar activeSection={activeSection} onSelectSection={onSelectSection} />

      <div className="app-main">
        <header className="topbar">
          <div>
            <h1 className="topbar-title">BondX Workspace</h1>
            <p className="topbar-subtitle">High-Precision Bond Pricing Engine</p>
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
