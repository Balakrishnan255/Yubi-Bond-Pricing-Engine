import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from '../App';
import { ApiClientError } from '../services/apiClient';
import * as analyticsService from '../services/analyticsService';
import * as batchService from '../services/batchService';
import * as bondService from '../services/bondService';
import * as healthService from '../services/healthService';
import * as marketDataService from '../services/marketDataService';
import * as pricingService from '../services/pricingService';
import type { BondSummaryResponse } from '../types/bond';
import type { PagedResponse } from '../types/common';

const SAMPLE_BOND_SUMMARY: BondSummaryResponse = {
  bondId: 'BENCH-5Y',
  name: 'Benchmark 5Y Note',
  issuer: 'BondX Treasury',
  currency: 'USD',
  faceValue: 10000,
  issueDate: '2025-01-01',
  maturityDate: '2030-01-01',
  couponRate: 0.08,
  couponFrequency: 'ANNUAL',
};

const EMPTY_SNAPSHOT_PAGE = {
  content: [],
  page: 0,
  size: 5,
  totalElements: 0,
  totalPages: 0,
  last: true,
};

function setupDefaultMocks() {
  vi.spyOn(healthService, 'fetchBackendHealth').mockResolvedValue({
    status: 'UP',
    application: 'bond-pricing-engine',
  });
  vi.spyOn(bondService, 'listBonds').mockResolvedValue({
    content: [SAMPLE_BOND_SUMMARY],
    page: 0,
    size: 10,
    totalElements: 1,
    totalPages: 1,
    last: true,
  } satisfies PagedResponse<BondSummaryResponse>);
  vi.spyOn(marketDataService, 'listSnapshots').mockResolvedValue(EMPTY_SNAPSHOT_PAGE);
}

describe('BondX React Frontend Workflows', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    window.location.hash = '#/dashboard';
  });

  it('renders dashboard telemetry from live APIs and handles unreachable backend gracefully', async () => {
    setupDefaultMocks();
    render(<App />);

    expect(await screen.findByText('Backend: UP')).toBeInTheDocument();
    expect(screen.getByText('bond-pricing-engine')).toBeInTheDocument();

    vi.restoreAllMocks();
    vi.spyOn(healthService, 'fetchBackendHealth').mockRejectedValue(
      new ApiClientError(0, 'Unable to reach backend API', {}, true)
    );
    vi.spyOn(bondService, 'listBonds').mockRejectedValue(
      new ApiClientError(0, 'Unable to reach backend API', {}, true)
    );
    vi.spyOn(marketDataService, 'listSnapshots').mockRejectedValue(
      new ApiClientError(0, 'Unable to reach backend API', {}, true)
    );

    render(<App />);
    expect(await screen.findByText('Backend: Unreachable')).toBeInTheDocument();
  });

  it('supports Bond Catalog listing, creation, and conflict error display', async () => {
    const user = userEvent.setup();
    setupDefaultMocks();
    const createSpy = vi.spyOn(bondService, 'createBond').mockRejectedValueOnce(
      new ApiClientError(409, "Bond with bondId 'BENCH-5Y' already exists")
    );

    render(<App />);
    const nav = within(await screen.findByRole('navigation'));
    await user.click(nav.getByRole('button', { name: /Bond Catalog/i }));

    expect(await screen.findByText('Benchmark 5Y Note')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: '+ Create Bond' }));

    await user.type(screen.getByLabelText('Bond Identifier'), 'BENCH-5Y');
    await user.type(screen.getByLabelText('Instrument Name'), 'Dup Bond');
    await user.type(screen.getByLabelText('Issuer'), 'Treasury');
    await user.click(screen.getByRole('button', { name: 'Create Bond' }));

    expect(createSpy).toHaveBeenCalledTimes(1);
    expect(
      await screen.findByText("Bond with bondId 'BENCH-5Y' already exists")
    ).toBeInTheDocument();
  });

  it('surfaces backend row-level CSV validation errors on Market Data import', async () => {
    const user = userEvent.setup();
    setupDefaultMocks();
    vi.spyOn(marketDataService, 'importMarketDataJson').mockRejectedValue(
      new ApiClientError(400, 'Market data import validation failed', {
        'row[2].yield': 'yield must be numeric',
      })
    );

    render(<App />);
    const nav = within(await screen.findByRole('navigation'));
    await user.click(nav.getByRole('button', { name: /Market Data/i }));

    await user.click(screen.getByRole('tab', { name: 'Raw CSV Content (JSON)' }));
    await user.type(screen.getByLabelText('CSV Content'), 'invalid,csv');
    await user.click(screen.getByRole('button', { name: 'Import Market Data' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Market data import validation failed');
    expect(alert).toHaveTextContent('row[2].yield');
  });

  it('executes Bond Valuation and distinguishes clean price, accrued interest, dirty price, and trace', async () => {
    const user = userEvent.setup();
    setupDefaultMocks();
    vi.spyOn(pricingService, 'valuateBond').mockResolvedValue({
      valuationRecordId: '11111111-1111-1111-1111-111111111111',
      bondId: 'BENCH-5Y',
      valuationDate: '2025-01-01',
      currency: 'USD',
      cleanPrice: 9241.84,
      dirtyPrice: 9241.84,
      accruedInterest: 0,
      marketYield: 0.1,
      futureCashFlowCount: 1,
      trace: {
        bondId: 'BENCH-5Y',
        valuationDate: '2025-01-01',
        marketYield: 0.1,
        currency: 'USD',
        discountDayCountConvention: 'THIRTY_360_US',
        compoundingConvention: 'ANNUAL',
        entries: [
          {
            accrualStartDate: '2025-01-01',
            accrualEndDate: '2026-01-01',
            paymentDate: '2026-01-01',
            couponAmount: 800,
            principalAmount: 0,
            totalCashFlow: 800,
            yearFraction: 1,
            discountFactor: 0.9090909091,
            presentValue: 727.272727,
          },
        ],
        unroundedDirtyPrice: 9241.8426,
        unroundedAccruedInterest: 0,
        unroundedCleanPrice: 9241.8426,
      },
    });

    render(<App />);
    const nav = within(await screen.findByRole('navigation'));
    await user.click(nav.getByRole('button', { name: /Bond Valuation/i }));

    await user.selectOptions(await screen.findByLabelText('Catalog Bond'), 'BENCH-5Y');
    await user.click(screen.getByRole('button', { name: 'Calculate Bond Price' }));

    expect(await screen.findByText('Clean Price')).toBeInTheDocument();
    expect(screen.getByText('Accrued Interest')).toBeInTheDocument();
    expect(screen.getByText('Dirty Price (Full / Invoice)')).toBeInTheDocument();
    expect(screen.getAllByText('$9,241.84').length).toBeGreaterThanOrEqual(2);
    expect(screen.getByText('Cash-Flow Present-Value Contributions (Backend Trace)')).toBeInTheDocument();
  });

  it('displays Yield Sensitivity and Price Elasticity metrics from backend responses', async () => {
    const user = userEvent.setup();
    setupDefaultMocks();

    vi.spyOn(analyticsService, 'calculateSensitivity').mockResolvedValue({
      bondId: 'BENCH-5Y',
      valuationDate: '2025-01-01',
      currency: 'USD',
      valuationYield: 0.1,
      compoundingConvention: 'ANNUAL',
      discountDayCountConvention: 'THIRTY_360_US',
      macaulayDuration: 4.2839,
      modifiedDuration: 3.8945,
      dv01: 3.6,
      convexity: 20.1234,
      unroundedDirtyPrice: 9241.8426,
      futureCashFlowCount: 5,
      dv01SignConvention: 'POSITIVE_FOR_PRICE_SENSITIVITY',
    });

    vi.spyOn(analyticsService, 'calculateElasticity').mockResolvedValue({
      referencePrice: 1000,
      proposedPrice: 950,
      referenceDemandQuantity: 1000,
      estimatedDemandQuantity: 1080,
      priceChangePercentage: -5,
      demandChangePercentage: 8,
      localLinearDemandChangePercentage: 7.5,
      elasticityCoefficient: -1.5,
      elasticityRegime: 'ELASTIC',
      signConvention: 'DOWNWARD_SLOPING',
    });

    render(<App />);

    const nav = within(await screen.findByRole('navigation'));
    await user.click(nav.getByRole('button', { name: /Yield Sensitivity/i }));
    await user.selectOptions(await screen.findByLabelText('Catalog Bond'), 'BENCH-5Y');
    await user.click(screen.getByRole('button', { name: 'Calculate Sensitivity' }));

    expect((await screen.findAllByText('4.2839')).length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText('$3.60')).toBeInTheDocument();

    await user.click(nav.getByRole('button', { name: /Price Elasticity/i }));
    await user.click(screen.getByRole('button', { name: 'Estimate Demand' }));

    expect(await screen.findByText('Elastic Demand (|E| > 1)')).toBeInTheDocument();
    expect(screen.getByText('1,080.00')).toBeInTheDocument();
  });

  it('executes Batch Valuation preserving order and rendering per-item success and failure diagnostics', async () => {
    const user = userEvent.setup();
    setupDefaultMocks();

    vi.spyOn(batchService, 'executeBatchValuation').mockResolvedValue({
      batchId: 'batch-uuid-1234',
      persisted: false,
      executionMode: 'PARALLEL',
      configuredConcurrency: 4,
      configuredQueueCapacity: 1000,
      totalCount: 2,
      successCount: 1,
      failureCount: 1,
      processingDurationMillis: 15,
      startedAt: '2025-01-01T12:00:00Z',
      completedAt: '2025-01-01T12:00:00Z',
      results: [
        {
          correlationId: 'ITEM-1',
          bondId: 'BENCH-5Y',
          status: 'SUCCESS',
          failureType: null,
          valuation: {
            valuationRecordId: null,
            bondId: 'BENCH-5Y',
            valuationDate: '2025-01-01',
            currency: 'USD',
            cleanPrice: 9241.84,
            dirtyPrice: 9241.84,
            accruedInterest: 0,
            marketYield: 0.1,
            futureCashFlowCount: 5,
            trace: {
              bondId: 'BENCH-5Y',
              valuationDate: '2025-01-01',
              marketYield: 0.1,
              currency: 'USD',
              discountDayCountConvention: 'THIRTY_360_US',
              compoundingConvention: 'ANNUAL',
              entries: [],
              unroundedDirtyPrice: 9241.84,
              unroundedAccruedInterest: 0,
              unroundedCleanPrice: 9241.84,
            },
          },
          errorMessage: null,
        },
        {
          correlationId: 'ITEM-2',
          bondId: 'MISSING',
          status: 'FAILURE',
          failureType: 'VALIDATION_ERROR',
          valuation: null,
          errorMessage: 'Bond not found: MISSING',
        },
      ],
    });

    render(<App />);
    const nav = within(await screen.findByRole('navigation'));
    await user.click(nav.getByRole('button', { name: /Batch Valuation/i }));

    await user.type(screen.getByLabelText('Row 1 Bond ID'), 'BENCH-5Y');
    await user.click(screen.getByRole('button', { name: '+ Add Item' }));
    await user.clear(screen.getByLabelText('Row 2 Bond ID'));
    await user.type(screen.getByLabelText('Row 2 Bond ID'), 'MISSING');

    await user.click(screen.getByRole('button', { name: 'Execute Batch (2)' }));

    expect(await screen.findByText('1 Succeeded')).toBeInTheDocument();
    expect(screen.getByText('1 Failed')).toBeInTheDocument();

    const tables = screen.getAllByRole('table');
    const resultsTable = tables[1];
    const bodyRows = within(resultsTable).getAllByRole('row').slice(1);
    expect(bodyRows).toHaveLength(2);
    expect(bodyRows[0]).toHaveTextContent('ITEM-1');
    expect(bodyRows[0]).toHaveTextContent('SUCCESS');
    expect(bodyRows[1]).toHaveTextContent('ITEM-2');
    expect(bodyRows[1]).toHaveTextContent('FAILURE');
    expect(bodyRows[1]).toHaveTextContent('[VALIDATION_ERROR] Bond not found: MISSING');
  });
});
