import { AxiosError, AxiosHeaders, CanceledError } from 'axios';
import { describe, expect, it, vi, beforeEach } from 'vitest';
import { resolveApiBaseUrl } from '../config/env';
import {
  ApiClientError,
  httpClient,
  isRequestAborted,
  normalizeApiError,
} from '../services/apiClient';
import { calculateElasticity, calculateSensitivity } from '../services/analyticsService';
import { executeBatchValuation } from '../services/batchService';
import { createBond, listBonds, updateBond } from '../services/bondService';
import { importMarketDataFile, importMarketDataJson } from '../services/marketDataService';
import { valuateBond } from '../services/pricingService';

describe('apiClient & domain services', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('normalizes backend ApiErrorResponse including fieldErrors', () => {
    const axiosErr = new AxiosError(
      'Request failed',
      'ERR_BAD_REQUEST',
      undefined,
      undefined,
      {
        status: 400,
        statusText: 'Bad Request',
        headers: {},
        config: { headers: new AxiosHeaders() },
        data: {
          timestamp: '2025-01-01T00:00:00Z',
          status: 400,
          error: 'Bad Request',
          message: 'Market data import validation failed',
          path: '/api/v1/market-data/import',
          fieldErrors: { 'row[2].yield': 'yield must be numeric' },
        },
      }
    );

    const normalized = normalizeApiError(axiosErr);
    expect(normalized).toBeInstanceOf(ApiClientError);
    expect(normalized.status).toBe(400);
    expect(normalized.isNetworkError).toBe(false);
    expect(normalized.message).toBe('Market data import validation failed');
    expect(normalized.fieldErrors['row[2].yield']).toBe('yield must be numeric');
  });

  it('normalizes network unreachable errors cleanly', () => {
    const networkErr = new AxiosError('Network Error', 'ERR_NETWORK');
    const normalized = normalizeApiError(networkErr);
    expect(normalized.isNetworkError).toBe(true);
    expect(normalized.status).toBe(0);
    expect(normalized.message).toContain('Unable to reach backend API');
  });

  it('invokes exact versioned REST endpoints and DTO payloads', async () => {
    const getSpy = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: { content: [] } });
    const postSpy = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: {} });
    const putSpy = vi.spyOn(httpClient, 'put').mockResolvedValue({ data: {} });

    await listBonds({ currency: 'usd', issuer: 'Treasury', page: 1, size: 10 });
    expect(getSpy).toHaveBeenCalledWith('/api/v1/bonds', {
      params: { page: 1, size: 10, currency: 'USD', issuer: 'Treasury' },
      signal: undefined,
    });

    await createBond({
      bondId: 'B1',
      name: 'Bond 1',
      issuer: 'Issuer',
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
    });
    expect(postSpy).toHaveBeenNthCalledWith(
      1,
      '/api/v1/bonds',
      expect.objectContaining({ bondId: 'B1' }),
      expect.any(Object)
    );

    await updateBond('B1', {
      name: 'Bond 1 Updated',
      issuer: 'Issuer',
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
    });
    expect(putSpy).toHaveBeenCalledWith(
      '/api/v1/bonds/B1',
      expect.objectContaining({ name: 'Bond 1 Updated' }),
      expect.any(Object)
    );

    await importMarketDataJson({ sourceFile: 'c.csv', csvContent: 'hdr' });
    expect(postSpy).toHaveBeenNthCalledWith(
      2,
      '/api/v1/market-data/import',
      { sourceFile: 'c.csv', csvContent: 'hdr' },
      expect.any(Object)
    );

    const file = new File(['hdr'], 'test.csv', { type: 'text/csv' });
    await importMarketDataFile(file);
    expect(postSpy.mock.calls[2][0]).toBe('/api/v1/market-data/import');
    expect(postSpy.mock.calls[2][1]).toBeInstanceOf(FormData);
    expect(postSpy.mock.calls[2][2]?.headers).toBeUndefined();

    const canceled = new CanceledError('Request canceled');
    expect(isRequestAborted(canceled)).toBe(true);

    const valReq = {
      bondId: 'B1',
      valuationDate: '2025-01-01',
      marketYield: 0.06,
      dayCountConvention: 'THIRTY_360_US' as const,
      compoundingConvention: 'ANNUAL' as const,
      persistRecord: true,
    };

    await valuateBond(valReq);
    expect(postSpy).toHaveBeenNthCalledWith(
      4,
      '/api/v1/pricing/valuate',
      valReq,
      expect.any(Object)
    );

    await calculateSensitivity({ valuationRequest: valReq });
    expect(postSpy).toHaveBeenNthCalledWith(
      5,
      '/api/v1/analytics/sensitivity',
      { valuationRequest: valReq },
      expect.any(Object)
    );

    await calculateElasticity({
      proposedPrice: 950,
      referencePrice: 1000,
      referenceDemandQuantity: 1000,
      elasticityCoefficient: -1.5,
    });
    expect(postSpy).toHaveBeenNthCalledWith(
      6,
      '/api/v1/analytics/elasticity',
      expect.objectContaining({ elasticityCoefficient: -1.5 }),
      expect.any(Object)
    );

    await executeBatchValuation({
      executionMode: 'PARALLEL',
      persistResults: false,
      items: [{ correlationId: 'ITEM-1', valuationRequest: valReq }],
    });
    expect(postSpy).toHaveBeenNthCalledWith(
      7,
      '/api/v1/batches',
      expect.objectContaining({ executionMode: 'PARALLEL' }),
      expect.any(Object)
    );
  });

  it('resolves API base URL for both local dev and container same-origin mode', () => {
    expect(resolveApiBaseUrl(undefined)).toBe('http://localhost:8080');
    expect(resolveApiBaseUrl('http://localhost:8080/')).toBe('http://localhost:8080');
    expect(resolveApiBaseUrl('/')).toBe('');
    expect(resolveApiBaseUrl('')).toBe('');
    expect(resolveApiBaseUrl('  ')).toBe('');
  });
});
