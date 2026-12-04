import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { CanceledError } from 'axios';
import { useState } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  createDefaultValuationState,
  ValuationInputFields,
  type ValuationFormState,
} from '../features/pricing/ValuationInputFields';
import { ValuationResultPanel } from '../features/pricing/ValuationResultPanel';
import { BondsPage } from '../pages/BondsPage';
import { MarketDataPage } from '../pages/MarketDataPage';
import { SensitivityPage } from '../pages/SensitivityPage';
import * as analyticsService from '../services/analyticsService';
import * as bondService from '../services/bondService';
import * as marketDataService from '../services/marketDataService';
import type { BondResponse } from '../types/bond';
import type { MarketDataSnapshotResponse } from '../types/marketData';
import type { BondValuationResponse } from '../types/pricing';
import { formatCurrency } from '../utils/formatters';

function createDeferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason?: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

function makeBondDetail(bondId: string, name: string): BondResponse {
  return {
    bondId,
    name,
    issuer: 'Treasury',
    currency: 'USD',
    faceValue: 1000,
    issueDate: '2025-01-01',
    maturityDate: '2030-01-01',
    terms: {
      couponRate: 0.05,
      couponFrequency: 'ANNUAL',
      paymentRule: 'REGULAR',
      dayCountConvention: 'THIRTY_360_US',
      compoundingConvention: 'ANNUAL',
      paymentFrequency: 'ANNUAL',
    },
    createdAt: '2025-01-01T00:00:00Z',
  };
}

function makeSnapshotDetail(snapshotId: string, sourceFile: string): MarketDataSnapshotResponse {
  return {
    snapshotId,
    createdAt: '2025-01-01T00:00:00Z',
    sourceFile,
    observationDates: ['2025-01-01'],
    observations: [
      {
        observationId: `OBS-${snapshotId}`,
        observationDate: '2025-01-01',
        yield: 0.045,
        currency: 'USD',
        instrumentReference: 'UST-5Y',
        maturityDate: '2030-01-01',
        tenor: '5Y',
      },
    ],
    observationCount: 1,
    contentHash: `hash-${snapshotId}`,
  };
}

describe('Phase 12.1 Audit Fixes', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('formats USD (2dp), JPY (0dp), and BHD (3dp) using currency native fraction digits', () => {
    expect(formatCurrency(9241.84, 'USD')).toBe('$9,241.84');
    expect(formatCurrency(10000, 'JPY')).toBe('¥10,000');
    expect(formatCurrency(1000.25, 'BHD')).toBe('BHD\u00a01,000.250');
  });

  it('formats DV01 in SensitivityPage with exact currency scale for JPY and BHD', async () => {
    const user = userEvent.setup();
    vi.spyOn(bondService, 'listBonds').mockResolvedValue({
      content: [
        {
          bondId: 'BOND-JPY',
          name: 'JGB 5Y',
          issuer: 'Japan',
          currency: 'JPY',
          faceValue: 10000,
          issueDate: '2025-01-01',
          maturityDate: '2030-01-01',
          couponRate: 0.01,
          couponFrequency: 'SEMIANNUAL',
        },
        {
          bondId: 'BOND-BHD',
          name: 'Bahrain 5Y',
          issuer: 'CBB',
          currency: 'BHD',
          faceValue: 1000,
          issueDate: '2025-01-01',
          maturityDate: '2030-01-01',
          couponRate: 0.05,
          couponFrequency: 'SEMIANNUAL',
        },
      ],
      page: 0,
      size: 100,
      totalElements: 2,
      totalPages: 1,
      last: true,
    });
    vi.spyOn(marketDataService, 'listSnapshots').mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
      last: true,
    });

    const calcSpy = vi
      .spyOn(analyticsService, 'calculateSensitivity')
      .mockResolvedValueOnce({
        bondId: 'BOND-JPY',
        valuationDate: '2025-01-01',
        currency: 'JPY',
        valuationYield: 0.01,
        compoundingConvention: 'SEMIANNUAL',
        discountDayCountConvention: 'ACT_365_FIXED',
        macaulayDuration: 4.8,
        modifiedDuration: 4.776,
        dv01: 5,
        convexity: 24.5,
        unroundedDirtyPrice: 10000,
        futureCashFlowCount: 10,
        dv01SignConvention: 'POSITIVE_MAGNITUDE_FOR_APPROXIMATE_PRICE_DECREASE_ON_1BP_YIELD_INCREASE',
      })
      .mockResolvedValueOnce({
        bondId: 'BOND-BHD',
        valuationDate: '2025-01-01',
        currency: 'BHD',
        valuationYield: 0.05,
        compoundingConvention: 'SEMIANNUAL',
        discountDayCountConvention: 'ACT_365_FIXED',
        macaulayDuration: 4.5,
        modifiedDuration: 4.39,
        dv01: 0.439,
        convexity: 21.1,
        unroundedDirtyPrice: 1000,
        futureCashFlowCount: 10,
        dv01SignConvention: 'POSITIVE_MAGNITUDE_FOR_APPROXIMATE_PRICE_DECREASE_ON_1BP_YIELD_INCREASE',
      });

    render(<SensitivityPage />);

    await user.selectOptions(await screen.findByLabelText('Catalog Bond'), 'BOND-JPY');
    await user.click(screen.getByRole('button', { name: 'Calculate Sensitivity' }));
    expect(await screen.findByText('¥5')).toBeInTheDocument();

    await user.selectOptions(screen.getByLabelText('Catalog Bond'), 'BOND-BHD');
    await user.click(screen.getByRole('button', { name: 'Calculate Sensitivity' }));
    expect(await screen.findByText(/BHD\s*0\.439/)).toBeInTheDocument();
    expect(calcSpy).toHaveBeenCalledTimes(2);
  });

  it('ignores Axios CanceledError without rendering warning banners in SensitivityPage', async () => {
    vi.spyOn(bondService, 'listBonds').mockRejectedValue(new CanceledError('aborted'));
    vi.spyOn(marketDataService, 'listSnapshots').mockRejectedValue(
      new CanceledError('aborted')
    );

    render(<SensitivityPage />);

    await waitFor(() => {
      expect(screen.queryByRole('status')).not.toBeInTheDocument();
    });
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('auto-selects snapshot observation without overwriting concurrent user edits', async () => {
    const user = userEvent.setup();
    const deferredSnap = createDeferred<MarketDataSnapshotResponse>();
    vi.spyOn(marketDataService, 'getSnapshot').mockReturnValue(deferredSnap.promise);

    function Harness() {
      const [state, setState] = useState<ValuationFormState>(() => ({
        ...createDefaultValuationState('B1'),
        yieldMode: 'SNAPSHOT',
        valuationDate: '2025-01-01',
      }));
      return (
        <ValuationInputFields
          idPrefix="test"
          value={state}
          onChange={setState}
          bonds={[]}
          snapshots={[
            {
              snapshotId: 'SNAP-1',
              createdAt: '2025-01-01T00:00:00Z',
              sourceFile: 'snap1.csv',
              observationCount: 1,
              contentHash: 'h1',
            },
          ]}
        />
      );
    }

    render(<Harness />);

    await user.selectOptions(screen.getByLabelText('Market-Data Snapshot'), 'SNAP-1');

    // User edits valuation date & day-count convention while getSnapshot is still pending
    const dateInput = screen.getByLabelText('Valuation Date') as HTMLInputElement;
    await user.clear(dateInput);
    await user.type(dateInput, '2025-06-15');
    await user.selectOptions(
      screen.getByLabelText('Discount Day-Count Convention'),
      'ACT_ACT_ISDA'
    );

    // Resolve snapshot async response afterward
    deferredSnap.resolve(makeSnapshotDetail('SNAP-1', 'snap1.csv'));

    expect(
      await screen.findByDisplayValue(/OBS-SNAP-1/)
    ).toBeInTheDocument();
    expect((screen.getByLabelText('Valuation Date') as HTMLInputElement).value).toBe(
      '2025-06-15'
    );
    expect(
      (screen.getByLabelText('Discount Day-Count Convention') as HTMLSelectElement).value
    ).toBe('ACT_ACT_ISDA');
  });

  it('prevents out-of-order Inspect responses from overwriting newer selection in BondsPage', async () => {
    const user = userEvent.setup();

    vi.spyOn(bondService, 'listBonds').mockResolvedValue({
      content: [
        {
          bondId: 'BOND-A',
          name: 'Bond Alpha',
          issuer: 'Treasury',
          currency: 'USD',
          faceValue: 1000,
          issueDate: '2025-01-01',
          maturityDate: '2030-01-01',
          couponRate: 0.05,
          couponFrequency: 'ANNUAL',
        },
        {
          bondId: 'BOND-B',
          name: 'Bond Beta',
          issuer: 'Treasury',
          currency: 'USD',
          faceValue: 1000,
          issueDate: '2025-01-01',
          maturityDate: '2030-01-01',
          couponRate: 0.06,
          couponFrequency: 'ANNUAL',
        },
      ],
      page: 0,
      size: 10,
      totalElements: 2,
      totalPages: 1,
      last: true,
    });

    const bondADeferred = createDeferred<BondResponse>();
    const bondBDeferred = createDeferred<BondResponse>();
    vi.spyOn(bondService, 'getBond').mockImplementation((id) => {
      if (id === 'BOND-A') return bondADeferred.promise;
      return bondBDeferred.promise;
    });

    render(<BondsPage />);
    const bondInspectBtns = await screen.findAllByRole('button', { name: 'Inspect' });
    await user.click(bondInspectBtns[0]);
    await user.click(bondInspectBtns[1]);

    bondBDeferred.resolve(makeBondDetail('BOND-B', 'Bond Beta Detailed'));
    expect(await screen.findByText('Bond Beta Detailed')).toBeInTheDocument();

    // Older Bond A response resolves later — must be ignored
    bondADeferred.resolve(makeBondDetail('BOND-A', 'Bond Alpha Detailed'));
    await waitFor(() => {
      expect(screen.queryByText('Bond Alpha Detailed')).not.toBeInTheDocument();
    });
    expect(screen.getByText('Bond Beta Detailed')).toBeInTheDocument();
  });

  it('prevents out-of-order Inspect responses and ignores CanceledError in MarketDataPage', async () => {
    const user = userEvent.setup();

    vi.spyOn(marketDataService, 'listSnapshots').mockResolvedValue({
      content: [
        {
          snapshotId: 'SNAP-A',
          createdAt: '2025-01-01T00:00:00Z',
          sourceFile: 'alpha.csv',
          observationCount: 1,
          contentHash: 'hash-alpha-0000000000',
        },
        {
          snapshotId: 'SNAP-B',
          createdAt: '2025-01-01T00:00:00Z',
          sourceFile: 'beta.csv',
          observationCount: 1,
          contentHash: 'hash-beta-00000000000',
        },
      ],
      page: 0,
      size: 10,
      totalElements: 2,
      totalPages: 1,
      last: true,
    });

    const snapADeferred = createDeferred<MarketDataSnapshotResponse>();
    const snapBDeferred = createDeferred<MarketDataSnapshotResponse>();
    vi.spyOn(marketDataService, 'getSnapshot').mockImplementation((id) => {
      if (id === 'SNAP-A') return snapADeferred.promise;
      return snapBDeferred.promise;
    });

    render(<MarketDataPage />);
    const snapInspectBtns = await screen.findAllByRole('button', { name: 'Inspect' });
    await user.click(snapInspectBtns[0]);
    await user.click(snapInspectBtns[1]);

    // Canceled older A should not render error banner
    snapADeferred.reject(new CanceledError('aborted'));
    snapBDeferred.resolve(makeSnapshotDetail('SNAP-B', 'beta.csv'));

    expect(await screen.findByText('OBS-SNAP-B')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('renders large cash-flow chart with scrollable minimum SVG width for 60 entries', () => {
    const entries = Array.from({ length: 60 }, (_, idx) => ({
      accrualStartDate: '2025-01-01',
      accrualEndDate: '2025-02-01',
      paymentDate: `2025-${String((idx % 12) + 1).padStart(2, '0')}-01`,
      couponAmount: 5,
      principalAmount: idx === 59 ? 1000 : 0,
      totalCashFlow: idx === 59 ? 1005 : 5,
      yearFraction: 0.08333333,
      discountFactor: 0.99,
      presentValue: idx === 59 ? 750 : 4.95,
    }));

    const valuation: BondValuationResponse = {
      valuationRecordId: null,
      bondId: 'MONTHLY-60',
      valuationDate: '2025-01-01',
      currency: 'USD',
      cleanPrice: 1000,
      dirtyPrice: 1000,
      accruedInterest: 0,
      marketYield: 0.05,
      futureCashFlowCount: 60,
      trace: {
        bondId: 'MONTHLY-60',
        valuationDate: '2025-01-01',
        marketYield: 0.05,
        currency: 'USD',
        discountDayCountConvention: 'THIRTY_360_US',
        compoundingConvention: 'MONTHLY',
        entries,
        unroundedDirtyPrice: 1000,
        unroundedAccruedInterest: 0,
        unroundedCleanPrice: 1000,
      },
    };

    const { container } = render(<ValuationResultPanel valuation={valuation} />);
    const svg = container.querySelector('svg[role="img"]');
    expect(svg).not.toBeNull();
    expect(Number(svg?.getAttribute('width'))).toBeGreaterThanOrEqual(4352);
    expect(svg?.querySelectorAll('rect').length).toBe(60);
  });
});
