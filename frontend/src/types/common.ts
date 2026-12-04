export type CouponFrequency = 'ANNUAL' | 'SEMIANNUAL' | 'QUARTERLY' | 'MONTHLY';

export type CouponPaymentRule = 'REGULAR' | 'END_OF_MONTH';

export type DayCountConvention =
  | 'ACT_360'
  | 'ACT_365_FIXED'
  | 'ACT_ACT_ISDA'
  | 'THIRTY_360_US';

export type CompoundingConvention =
  | 'ANNUAL'
  | 'SEMIANNUAL'
  | 'QUARTERLY'
  | 'MONTHLY'
  | 'CONTINUOUS';

export interface PagedResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface ApiErrorResponse {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
  fieldErrors: Record<string, string>;
}

export const COUPON_FREQUENCIES: CouponFrequency[] = [
  'ANNUAL',
  'SEMIANNUAL',
  'QUARTERLY',
  'MONTHLY',
];

export const COUPON_PAYMENT_RULES: CouponPaymentRule[] = ['REGULAR', 'END_OF_MONTH'];

export const DAY_COUNT_CONVENTIONS: DayCountConvention[] = [
  'ACT_360',
  'ACT_365_FIXED',
  'ACT_ACT_ISDA',
  'THIRTY_360_US',
];

export const COMPOUNDING_CONVENTIONS: CompoundingConvention[] = [
  'ANNUAL',
  'SEMIANNUAL',
  'QUARTERLY',
  'MONTHLY',
  'CONTINUOUS',
];
