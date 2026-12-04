export interface MarketDataImportRequest {
  sourceFile: string;
  csvContent: string;
}

export interface MarketObservationResponse {
  observationId: string;
  observationDate: string;
  yield: number;
  currency: string;
  instrumentReference: string;
  maturityDate: string | null;
  tenor: string | null;
}

export interface MarketDataSnapshotResponse {
  snapshotId: string;
  createdAt: string;
  sourceFile: string;
  observationDates: string[];
  observations: MarketObservationResponse[];
  observationCount: number;
  contentHash: string;
}

export interface MarketDataSnapshotSummaryResponse {
  snapshotId: string;
  createdAt: string;
  sourceFile: string;
  observationCount: number;
  contentHash: string;
}
