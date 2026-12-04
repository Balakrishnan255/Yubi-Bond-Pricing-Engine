import type { CompoundingConvention, DayCountConvention } from './common';

export interface BondValuationRequest {
  bondId: string;
  valuationDate: string;
  marketYield?: number | null;
  snapshotId?: string | null;
  marketDataReference?: string | null;
  dayCountConvention: DayCountConvention;
  compoundingConvention: CompoundingConvention;
  persistRecord: boolean;
}

export interface PricingTraceEntryResponse {
  accrualStartDate: string;
  accrualEndDate: string;
  paymentDate: string;
  couponAmount: number;
  principalAmount: number;
  totalCashFlow: number;
  yearFraction: number;
  discountFactor: number;
  presentValue: number;
}

export interface PricingTraceResponse {
  bondId: string;
  valuationDate: string;
  marketYield: number;
  currency: string;
  discountDayCountConvention: DayCountConvention;
  compoundingConvention: CompoundingConvention;
  entries: PricingTraceEntryResponse[];
  unroundedDirtyPrice: number;
  unroundedAccruedInterest: number;
  unroundedCleanPrice: number;
}

export interface BondValuationResponse {
  valuationRecordId: string | null;
  bondId: string;
  valuationDate: string;
  currency: string;
  cleanPrice: number;
  dirtyPrice: number;
  accruedInterest: number;
  marketYield: number;
  futureCashFlowCount: number;
  trace: PricingTraceResponse;
}
