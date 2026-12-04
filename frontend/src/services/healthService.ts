import { apiGet } from './apiClient';
import type { HealthStatus } from '../types/health';

export function fetchBackendHealth(signal?: AbortSignal): Promise<HealthStatus> {
  return apiGet<HealthStatus>('/api/v1/health', { signal });
}
