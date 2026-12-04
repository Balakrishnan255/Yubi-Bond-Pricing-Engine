import { apiGet, apiPost, apiPostMultipart } from './apiClient';
import type { PagedResponse } from '../types/common';
import type {
  MarketDataImportRequest,
  MarketDataSnapshotResponse,
  MarketDataSnapshotSummaryResponse,
} from '../types/marketData';

export function listSnapshots(
  page = 0,
  size = 20,
  signal?: AbortSignal
): Promise<PagedResponse<MarketDataSnapshotSummaryResponse>> {
  return apiGet<PagedResponse<MarketDataSnapshotSummaryResponse>>(
    '/api/v1/market-data/snapshots',
    { params: { page, size }, signal }
  );
}

export function getSnapshot(
  snapshotId: string,
  signal?: AbortSignal
): Promise<MarketDataSnapshotResponse> {
  return apiGet<MarketDataSnapshotResponse>(
    `/api/v1/market-data/snapshots/${encodeURIComponent(snapshotId)}`,
    { signal }
  );
}

export function importMarketDataJson(
  request: MarketDataImportRequest
): Promise<MarketDataSnapshotResponse> {
  return apiPost<MarketDataSnapshotResponse, MarketDataImportRequest>(
    '/api/v1/market-data/import',
    request
  );
}

export function importMarketDataFile(file: File): Promise<MarketDataSnapshotResponse> {
  const formData = new FormData();
  formData.append('file', file);
  return apiPostMultipart<MarketDataSnapshotResponse>(
    '/api/v1/market-data/import',
    formData
  );
}
