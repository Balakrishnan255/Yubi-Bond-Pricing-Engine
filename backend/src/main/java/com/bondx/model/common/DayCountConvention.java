package com.bondx.model.common;

/**
 * Supported fixed-income day-count conventions for accrual and year-fraction calculations.
 */
public enum DayCountConvention {
    ACT_360,
    ACT_365_FIXED,
    ACT_ACT_ISDA,
    THIRTY_360_US
}
