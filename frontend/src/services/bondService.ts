import { apiGet, apiPost, apiPut } from './apiClient';
import type {
  BondResponse,
  BondSummaryResponse,
  CreateBondRequest,
  UpdateBondRequest,
} from '../types/bond';
import type { PagedResponse } from '../types/common';

export interface ListBondsParams {
  currency?: string;
  issuer?: string;
  page?: number;
  size?: number;
}

export function listBonds(
  params: ListBondsParams = {},
  signal?: AbortSignal
): Promise<PagedResponse<BondSummaryResponse>> {
  const query: Record<string, string | number> = {
    page: params.page ?? 0,
    size: params.size ?? 20,
  };
  if (params.currency && params.currency.trim().length > 0) {
    query.currency = params.currency.trim().toUpperCase();
  }
  if (params.issuer && params.issuer.trim().length > 0) {
    query.issuer = params.issuer.trim();
  }
  return apiGet<PagedResponse<BondSummaryResponse>>('/api/v1/bonds', {
    params: query,
    signal,
  });
}

export function getBond(bondId: string, signal?: AbortSignal): Promise<BondResponse> {
  return apiGet<BondResponse>(`/api/v1/bonds/${encodeURIComponent(bondId)}`, { signal });
}

export function createBond(request: CreateBondRequest): Promise<BondResponse> {
  return apiPost<BondResponse, CreateBondRequest>('/api/v1/bonds', request);
}

export function updateBond(
  bondId: string,
  request: UpdateBondRequest
): Promise<BondResponse> {
  return apiPut<BondResponse, UpdateBondRequest>(
    `/api/v1/bonds/${encodeURIComponent(bondId)}`,
    request
  );
}
