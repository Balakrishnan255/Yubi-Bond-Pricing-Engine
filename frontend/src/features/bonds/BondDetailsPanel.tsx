import type { BondResponse } from '../../types/bond';
import {
  formatCurrency,
  formatEnumLabel,
  formatFractionAsPercent,
  formatTimestamp,
} from '../../utils/formatters';

interface BondDetailsPanelProps {
  bond: BondResponse;
  onEdit: () => void;
  onPriceBond?: (bondId: string) => void;
}

export function BondDetailsPanel({
  bond,
  onEdit,
  onPriceBond,
}: BondDetailsPanelProps) {
  return (
    <div className="card">
      <div className="card-header-row">
        <div>
          <h3 className="card-title">{bond.name}</h3>
          <p className="muted-text" style={{ marginBottom: 0 }}>
            <code>{bond.bondId}</code> &middot; {bond.issuer}
          </p>
        </div>
        <div className="button-row">
          {onPriceBond && (
            <button
              type="button"
              className="secondary-button"
              onClick={() => onPriceBond(bond.bondId)}
            >
              Value Bond
            </button>
          )}
          <button type="button" className="primary-button" onClick={onEdit}>
            Edit Terms
          </button>
        </div>
      </div>

      <dl className="kv-list" style={{ marginTop: 16 }}>
        <div className="kv-row">
          <dt>Currency</dt>
          <dd>{bond.currency}</dd>
        </div>
        <div className="kv-row">
          <dt>Face Value</dt>
          <dd className="mono-num">{formatCurrency(bond.faceValue, bond.currency)}</dd>
        </div>
        <div className="kv-row">
          <dt>Issue / Maturity</dt>
          <dd className="mono-num">
            {bond.issueDate} &rarr; {bond.maturityDate}
          </dd>
        </div>
        <div className="kv-row">
          <dt>Coupon Rate</dt>
          <dd className="mono-num">
            {bond.terms.couponRate} ({formatFractionAsPercent(bond.terms.couponRate, 4)})
          </dd>
        </div>
        <div className="kv-row">
          <dt>Coupon / Payment Frequency</dt>
          <dd>
            {formatEnumLabel(bond.terms.couponFrequency)} /{' '}
            {formatEnumLabel(bond.terms.paymentFrequency)}
          </dd>
        </div>
        <div className="kv-row">
          <dt>Payment Rule</dt>
          <dd>{formatEnumLabel(bond.terms.paymentRule)}</dd>
        </div>
        <div className="kv-row">
          <dt>Day-Count / Compounding</dt>
          <dd>
            {formatEnumLabel(bond.terms.dayCountConvention)} &middot;{' '}
            {formatEnumLabel(bond.terms.compoundingConvention)}
          </dd>
        </div>
        <div className="kv-row">
          <dt>Created At</dt>
          <dd>{formatTimestamp(bond.createdAt)}</dd>
        </div>
      </dl>
    </div>
  );
}
