import type { BondValuationRequest, BondValuationResponse } from './pricing';

export type BatchExecutionMode = 'SEQUENTIAL' | 'PARALLEL';

export type BatchItemStatus = 'SUCCESS' | 'FAILURE';

export type BatchFailureType =
  | 'NONE'
  | 'VALIDATION_ERROR'
  | 'PROCESSING_ERROR'
  | 'TASK_REJECTED'
  | 'INTERRUPTED';

export interface BatchValuationItemRequest {
  correlationId: string;
  valuationRequest: BondValuationRequest;
}

export interface BatchValuationRequest {
  executionMode: BatchExecutionMode;
  persistResults: boolean;
  items: BatchValuationItemRequest[];
}

export interface BatchValuationItemResponse {
  correlationId: string;
  bondId: string;
  status: BatchItemStatus;
  failureType: BatchFailureType | null;
  valuation: BondValuationResponse | null;
  errorMessage: string | null;
}

export interface BatchValuationResponse {
  batchId: string;
  persisted: boolean;
  executionMode: BatchExecutionMode;
  configuredConcurrency: number;
  configuredQueueCapacity: number;
  totalCount: number;
  successCount: number;
  failureCount: number;
  processingDurationMillis: number;
  startedAt: string;
  completedAt: string;
  results: BatchValuationItemResponse[];
}
