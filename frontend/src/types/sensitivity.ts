import type { CompoundingConvention, DayCountConvention } from './common';
import type { BondValuationRequest } from './pricing';

export interface YieldSensitivityRequest {
  valuationRequest: BondValuationRequest;
}

export interface YieldSensitivityResponse {
  bondId: string;
  valuationDate: string;
  currency: string;
  valuationYield: number;
  compoundingConvention: CompoundingConvention;
  discountDayCountConvention: DayCountConvention;
  macaulayDuration: number;
  modifiedDuration: number;
  dv01: number;
  convexity: number;
  unroundedDirtyPrice: number;
  futureCashFlowCount: number;
  dv01SignConvention: string;
}
