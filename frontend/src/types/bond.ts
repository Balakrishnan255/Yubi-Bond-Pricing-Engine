import type {
  CompoundingConvention,
  CouponFrequency,
  CouponPaymentRule,
  DayCountConvention,
} from './common';

export interface BondTermsRequest {
  couponRate: number;
  couponFrequency: CouponFrequency;
  paymentRule: CouponPaymentRule;
  dayCountConvention: DayCountConvention;
  compoundingConvention: CompoundingConvention;
  paymentFrequency: CouponFrequency;
}

export type BondTermsResponse = BondTermsRequest;

export interface CreateBondRequest {
  bondId: string;
  name: string;
  issuer: string;
  currency: string;
  faceValue: number;
  issueDate: string;
  maturityDate: string;
  terms: BondTermsRequest;
}

export interface UpdateBondRequest {
  name: string;
  issuer: string;
  currency: string;
  faceValue: number;
  issueDate: string;
  maturityDate: string;
  terms: BondTermsRequest;
}

export interface BondResponse {
  bondId: string;
  name: string;
  issuer: string;
  currency: string;
  faceValue: number;
  issueDate: string;
  maturityDate: string;
  terms: BondTermsResponse;
  createdAt: string;
}

export interface BondSummaryResponse {
  bondId: string;
  name: string;
  issuer: string;
  currency: string;
  faceValue: number;
  issueDate: string;
  maturityDate: string;
  couponRate: number;
  couponFrequency: CouponFrequency;
}
