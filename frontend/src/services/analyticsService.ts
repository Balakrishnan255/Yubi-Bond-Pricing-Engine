import { apiPost } from './apiClient';
import type {
  DemandCalculationRequest,
  DemandCalculationResponse,
} from '../types/elasticity';
import type {
  YieldSensitivityRequest,
  YieldSensitivityResponse,
} from '../types/sensitivity';

export function calculateSensitivity(
  request: YieldSensitivityRequest
): Promise<YieldSensitivityResponse> {
  return apiPost<YieldSensitivityResponse, YieldSensitivityRequest>(
    '/api/v1/analytics/sensitivity',
    request
  );
}

export function calculateElasticity(
  request: DemandCalculationRequest
): Promise<DemandCalculationResponse> {
  return apiPost<DemandCalculationResponse, DemandCalculationRequest>(
    '/api/v1/analytics/elasticity',
    request
  );
}
