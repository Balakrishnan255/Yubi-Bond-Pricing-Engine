package com.bondx.engine.schedule;

import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CashFlow;

import java.util.List;

/**
 * Pure Java engine contract for generating deterministic contractual {@link CashFlow} schedules
 * for a fixed-income bond without pricing or discounting calculations.
 */
public interface CashFlowScheduleGenerator {

    /**
     * Generates an immutable, chronologically ordered cash-flow schedule for {@code bond}
     * under the contractual conventions in {@code terms}.
     *
     * @param bond  core bond instrument definition (non-null)
     * @param terms contractual coupon and day-count terms (non-null)
     * @return unmodifiable chronological list of scheduled {@link CashFlow} items
     */
    List<CashFlow> generateSchedule(Bond bond, BondTerms terms);
}
