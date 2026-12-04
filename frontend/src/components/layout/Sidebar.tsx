export type NavSectionId =
  | 'dashboard'
  | 'pricing'
  | 'cashflows'
  | 'curves'
  | 'risk'
  | 'batch';

export interface NavItem {
  id: NavSectionId;
  label: string;
  available: boolean;
}

const NAV_ITEMS: NavItem[] = [
  { id: 'dashboard', label: 'Dashboard', available: true },
  { id: 'pricing', label: 'Bond Pricing', available: false },
  { id: 'cashflows', label: 'Cash Flows', available: false },
  { id: 'curves', label: 'Market Curves', available: false },
  { id: 'risk', label: 'Sensitivities', available: false },
  { id: 'batch', label: 'Batch & Audit', available: false },
];

interface SidebarProps {
  activeSection: NavSectionId;
  onSelectSection: (section: NavSectionId) => void;
}

export function Sidebar({ activeSection, onSelectSection }: SidebarProps) {
  return (
    <aside className="sidebar" aria-label="Primary Navigation">
      <div className="sidebar-brand">
        <span className="brand-mark">BX</span>
        <div>
          <div className="brand-title">BondX</div>
          <div className="brand-subtitle">Pricing Engine</div>
        </div>
      </div>

      <nav className="sidebar-nav">
        {NAV_ITEMS.map((item) => {
          const isActive = item.id === activeSection;
          return (
            <button
              key={item.id}
              type="button"
              className={`nav-item ${isActive ? 'nav-item-active' : ''}`}
              onClick={() => onSelectSection(item.id)}
            >
              <span>{item.label}</span>
              {!item.available && <span className="nav-badge">Planned</span>}
            </button>
          );
        })}
      </nav>
    </aside>
  );
}
