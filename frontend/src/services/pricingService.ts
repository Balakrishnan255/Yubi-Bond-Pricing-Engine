import { apiPost } from './apiClient';
import type { BondValuationRequest, BondValuationResponse } from '../types/pricing';

export function valuateBond(
  request: BondValuationRequest
): Promise<BondValuationResponse> {
  return apiPost<BondValuationResponse, BondValuationRequest>(
    '/api/v1/pricing/valuate',
    request
  );
}
