import type { BondValuationRequest } from './pricing';

export type ElasticityRegime = 'ELASTIC' | 'UNIT_ELASTIC' | 'INELASTIC';

export interface DemandCalculationRequest {
  proposedPrice?: number | null;
  valuationRequest?: BondValuationRequest | null;
  referencePrice: number;
  referenceDemandQuantity: number;
  elasticityCoefficient: number;
}

export interface DemandCalculationResponse {
  referencePrice: number;
  proposedPrice: number;
  referenceDemandQuantity: number;
  estimatedDemandQuantity: number;
  priceChangePercentage: number;
  demandChangePercentage: number;
  localLinearDemandChangePercentage: number;
  elasticityCoefficient: number;
  elasticityRegime: ElasticityRegime;
  signConvention: string;
}
