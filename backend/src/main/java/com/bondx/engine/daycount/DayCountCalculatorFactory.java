package com.bondx.engine.daycount;

import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Registry/factory resolving the {@link DayCountCalculator} implementation for each {@link DayCountConvention}.
 */
public final class DayCountCalculatorFactory {

    private static final Map<DayCountConvention, DayCountCalculator> CALCULATORS;

    static {
        EnumMap<DayCountConvention, DayCountCalculator> map = new EnumMap<>(DayCountConvention.class);
        register(map, new Actual360Calculator());
        register(map, new Actual365FixedCalculator());
        register(map, new ActualActualIsdaCalculator());
        register(map, new Thirty360UsCalculator());
        CALCULATORS = Collections.unmodifiableMap(map);
    }

    private DayCountCalculatorFactory() {
    }

    /**
     * Resolves the calculator for the supplied {@link DayCountConvention}.
     *
     * @throws DomainValidationException if {@code convention} is null or unsupported
     */
    public static DayCountCalculator getCalculator(DayCountConvention convention) {
        DomainInvariants.requireNonNull(convention, "dayCountConvention");
        DayCountCalculator calculator = CALCULATORS.get(convention);
        if (calculator == null) {
            throw new DomainValidationException("Unsupported day-count convention: " + convention);
        }
        return calculator;
    }

    /**
     * Convenience method computing a year fraction directly for a given convention.
     */
    public static BigDecimal yearFraction(
            DayCountConvention convention,
            LocalDate startDate,
            LocalDate endDate) {
        return getCalculator(convention).yearFraction(startDate, endDate);
    }

    private static void register(
            Map<DayCountConvention, DayCountCalculator> map,
            DayCountCalculator calculator) {
        map.put(calculator.convention(), calculator);
    }
}
