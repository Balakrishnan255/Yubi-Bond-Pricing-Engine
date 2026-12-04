import type { BondValuationResponse } from '../../types/pricing';
import {
  formatCurrency,
  formatDecimal,
  formatEnumLabel,
  formatFractionAsPercent,
} from '../../utils/formatters';

interface ValuationResultPanelProps {
  valuation: BondValuationResponse;
}

export function ValuationResultPanel({ valuation }: ValuationResultPanelProps) {
  const entries = valuation.trace?.entries ?? [];
  const maxPv = entries.reduce((acc, row) => Math.max(acc, Math.abs(row.presentValue)), 0);
  const slotWidth = entries.length > 0 ? Math.max(72, Math.floor(440 / entries.length)) : 72;
  const chartWidth = Math.max(480, 32 + entries.length * slotWidth);
  const barWidth = Math.min(44, slotWidth - 14);

  return (
    <div className="page-stack">
      <section className="card">
        <div className="card-header-row">
          <div>
            <h3 className="card-title">
              Valuation Output &mdash; <code>{valuation.bondId}</code>
            </h3>
            <p className="muted-text" style={{ marginBottom: 0 }}>
              As of <strong>{valuation.valuationDate}</strong> &middot; Yield{' '}
              <span className="mono-num">
                {valuation.marketYield} ({formatFractionAsPercent(valuation.marketYield, 4)})
              </span>{' '}
              &middot; {valuation.futureCashFlowCount} future cash flow
              {valuation.futureCashFlowCount === 1 ? '' : 's'}
            </p>
          </div>
          {valuation.valuationRecordId && (
            <span className="pill-badge">
              Saved ID: <code>{valuation.valuationRecordId.slice(0, 8)}...</code>
            </span>
          )}
        </div>

        <div className="kpi-grid" style={{ marginTop: 16 }}>
          <div className="kpi-card kpi-highlight">
            <div className="kpi-label">Clean Price</div>
            <div className="kpi-value mono-num">
              {formatCurrency(valuation.cleanPrice, valuation.currency)}
            </div>
            <div className="kpi-caption">
              Quoted market price excluding accrued coupon interest
            </div>
          </div>

          <div className="kpi-card">
            <div className="kpi-label">Accrued Interest</div>
            <div className="kpi-value mono-num">
              {formatCurrency(valuation.accruedInterest, valuation.currency)}
            </div>
            <div className="kpi-caption">
              Interest accrued from previous coupon date to valuation date
            </div>
          </div>

          <div className="kpi-card kpi-accent">
            <div className="kpi-label">Dirty Price (Full / Invoice)</div>
            <div className="kpi-value mono-num">
              {formatCurrency(valuation.dirtyPrice, valuation.currency)}
            </div>
            <div className="kpi-caption">
              Present value sum of discounted future cash flows (Clean + Accrued)
            </div>
          </div>
        </div>

        <dl className="kv-grid" style={{ marginTop: 16 }}>
          <div className="kv-box">
            <dt>Currency</dt>
            <dd>{valuation.currency}</dd>
          </div>
          <div className="kv-box">
            <dt>Discount Day-Count</dt>
            <dd>{formatEnumLabel(valuation.trace.discountDayCountConvention)}</dd>
          </div>
          <div className="kv-box">
            <dt>Compounding</dt>
            <dd>{formatEnumLabel(valuation.trace.compoundingConvention)}</dd>
          </div>
          <div className="kv-box">
            <dt>Unrounded Dirty / Accrued / Clean</dt>
            <dd className="mono-num">
              {formatDecimal(valuation.trace.unroundedDirtyPrice, 4, 8)} /{' '}
              {formatDecimal(valuation.trace.unroundedAccruedInterest, 4, 8)} /{' '}
              {formatDecimal(valuation.trace.unroundedCleanPrice, 4, 8)}
            </dd>
          </div>
        </dl>
      </section>

      {entries.length > 0 && (
        <section className="card">
          <h3 className="card-title">Cash-Flow Present-Value Contributions (Backend Trace)</h3>
          <div className="svg-chart-wrap" aria-label="Cash-flow present value bar chart">
            <svg
              viewBox={`0 0 ${chartWidth} 185`}
              width={chartWidth}
              height={185}
              className="svg-chart svg-chart-scrollable"
              style={{ minWidth: `${chartWidth}px` }}
              role="img"
            >
              {entries.map((entry, idx) => {
                const x = 16 + idx * slotWidth + (slotWidth - barWidth) / 2;
                const height = maxPv > 0 ? Math.max(4, (entry.presentValue / maxPv) * 115) : 4;
                const y = 138 - height;
                return (
                  <g key={`${entry.paymentDate}-${idx}`}>
                    <rect
                      x={x}
                      y={y}
                      width={barWidth}
                      height={height}
                      rx={4}
                      fill={entry.principalAmount > 0 ? '#3b82f6' : '#0ea5e9'}
                    />
                    <text
                      x={x + barWidth / 2}
                      y={y - 6}
                      textAnchor="middle"
                      fill="#cbd5e1"
                      fontSize="10"
                    >
                      {formatDecimal(entry.presentValue, 0, 2)}
                    </text>
                    <text
                      x={x + barWidth / 2}
                      y={160}
                      textAnchor="middle"
                      fill="#94a3b8"
                      fontSize="10"
                    >
                      {entry.paymentDate.slice(0, 7)}
                    </text>
                  </g>
                );
              })}
            </svg>
          </div>

          <div className="table-scroll" style={{ marginTop: 14 }}>
            <table className="data-table">
              <thead>
                <tr>
                  <th>Payment Date</th>
                  <th>Accrual Period</th>
                  <th className="num-col">Coupon</th>
                  <th className="num-col">Principal</th>
                  <th className="num-col">Total Cash Flow</th>
                  <th className="num-col">Year Fraction</th>
                  <th className="num-col">Discount Factor</th>
                  <th className="num-col">Present Value</th>
                </tr>
              </thead>
              <tbody>
                {entries.map((entry, idx) => (
                  <tr key={`${entry.paymentDate}-${idx}`}>
                    <td className="mono-num">{entry.paymentDate}</td>
                    <td className="mono-num">
                      {entry.accrualStartDate} &rarr; {entry.accrualEndDate}
                    </td>
                    <td className="num-col mono-num">
                      {formatDecimal(entry.couponAmount, 2, 4)}
                    </td>
                    <td className="num-col mono-num">
                      {formatDecimal(entry.principalAmount, 2, 4)}
                    </td>
                    <td className="num-col mono-num">
                      {formatDecimal(entry.totalCashFlow, 2, 4)}
                    </td>
                    <td className="num-col mono-num">
                      {formatDecimal(entry.yearFraction, 4, 8)}
                    </td>
                    <td className="num-col mono-num">
                      {formatDecimal(entry.discountFactor, 6, 10)}
                    </td>
                    <td className="num-col mono-num">
                      <strong>{formatDecimal(entry.presentValue, 2, 6)}</strong>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
    </div>
  );
}
