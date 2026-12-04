import { apiPost } from './apiClient';
import type { BatchValuationRequest, BatchValuationResponse } from '../types/batch';

export function executeBatchValuation(
  request: BatchValuationRequest
): Promise<BatchValuationResponse> {
  return apiPost<BatchValuationResponse, BatchValuationRequest>(
    '/api/v1/batches',
    request
  );
}
