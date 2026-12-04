export type NavSectionId =
  | 'dashboard'
  | 'bonds'
  | 'market-data'
  | 'pricing'
  | 'sensitivity'
  | 'elasticity'
  | 'batches';

export interface NavItem {
  id: NavSectionId;
  label: string;
  code: string;
}

export const NAV_ITEMS: NavItem[] = [
  { id: 'dashboard', label: 'Dashboard', code: '01' },
  { id: 'bonds', label: 'Bond Catalog', code: '02' },
  { id: 'market-data', label: 'Market Data', code: '03' },
  { id: 'pricing', label: 'Bond Valuation', code: '04' },
  { id: 'sensitivity', label: 'Yield Sensitivity', code: '05' },
  { id: 'elasticity', label: 'Price Elasticity', code: '06' },
  { id: 'batches', label: 'Batch Valuation', code: '07' },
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
          <div className="brand-subtitle">Fixed-Income Engine</div>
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
              aria-current={isActive ? 'page' : undefined}
              onClick={() => onSelectSection(item.id)}
            >
              <span>{item.label}</span>
              <span className="nav-code">{item.code}</span>
            </button>
          );
        })}
      </nav>
    </aside>
  );
}
