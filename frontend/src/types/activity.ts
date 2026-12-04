export type SessionActivityKind = 'VALUATION' | 'SENSITIVITY' | 'ELASTICITY' | 'BATCH';

export interface SessionActivityEntry {
  id: string;
  kind: SessionActivityKind;
  timestamp: string;
  reference: string;
  summary: string;
  persisted: boolean;
}
