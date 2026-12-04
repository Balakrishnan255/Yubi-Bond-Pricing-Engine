package com.bondx.engine.pricing;

import com.bondx.engine.pricing.PresentValueCalculator.PresentValueResult;
import com.bondx.engine.schedule.CashFlowScheduleGenerator;
import com.bondx.engine.schedule.RegularCashFlowScheduleGenerator;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CashFlow;
import com.bondx.model.bond.PricingResult;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.ValuationRequest;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Pure Java deterministic core bond pricing engine for BondX.
 * <p>
 * Composes Phase 5 {@link CashFlowScheduleGenerator}, Phase 4 day-count calculators,
 * {@link PresentValueCalculator}, and {@link AccruedInterestCalculator} while maintaining
 * unrounded internal amounts up to the final {@link PricingResult} monetary boundary.
 */
public class BondPricingEngine {

    private final CashFlowScheduleGenerator scheduleGenerator;
    private final PresentValueCalculator presentValueCalculator;
    private final AccruedInterestCalculator accruedInterestCalculator;

    public BondPricingEngine() {
        this(
                new RegularCashFlowScheduleGenerator(),
                new PresentValueCalculator(),
                new AccruedInterestCalculator()
        );
    }

    public BondPricingEngine(
            CashFlowScheduleGenerator scheduleGenerator,
            PresentValueCalculator presentValueCalculator,
            AccruedInterestCalculator accruedInterestCalculator) {
        this.scheduleGenerator = DomainInvariants.requireNonNull(scheduleGenerator, "scheduleGenerator");
        this.presentValueCalculator =
                DomainInvariants.requireNonNull(presentValueCalculator, "presentValueCalculator");
        this.accruedInterestCalculator =
                DomainInvariants.requireNonNull(accruedInterestCalculator, "accruedInterestCalculator");
    }

    /**
     * Values {@code bond} using the explicit {@code marketYield} on {@code request}.
     *
     * @throws DomainValidationException if inputs are inconsistent, valuationDate is outside
     *                                   {@code [issueDate, maturityDate]}, or marketYield is missing/invalid
     */
    public BondValuationResult price(Bond bond, BondTerms terms, ValuationRequest request) {
        DomainInvariants.requireNonNull(request, "request");
        if (request.marketYield() == null) {
            throw new DomainValidationException(
                    "ValuationRequest.marketYield must be provided for direct yield pricing"
            );
        }
        return priceWithYield(bond, terms, request, request.marketYield());
    }

    /**
     * Values {@code bond} using a {@link MarketData} observation matching {@code request} and {@code bond}.
     */
    public BondValuationResult price(
            Bond bond,
            BondTerms terms,
            ValuationRequest request,
            MarketData marketData) {
        DomainInvariants.requireNonNull(bond, "bond");
        DomainInvariants.requireNonNull(request, "request");
        DomainInvariants.requireNonNull(marketData, "marketData");

        if (!marketData.currency().equals(bond.currency())) {
            throw new DomainValidationException(
                    "MarketData currency (" + marketData.currency().getCurrencyCode()
                            + ") does not match bond currency (" + bond.currency().getCurrencyCode() + ")"
            );
        }
        if (!marketData.observationDate().equals(request.valuationDate())) {
            throw new DomainValidationException(
                    "MarketData observationDate (" + marketData.observationDate()
                            + ") must match valuationDate (" + request.valuationDate() + ")"
            );
        }
        if (request.marketDataReference() != null
                && !marketData.observationId().equals(request.marketDataReference())) {
            throw new DomainValidationException(
                    "MarketData observationId (" + marketData.observationId()
                            + ") does not match request.marketDataReference ("
                            + request.marketDataReference() + ")"
            );
        }

        return priceWithYield(bond, terms, request, marketData.yield());
    }

    private BondValuationResult priceWithYield(
            Bond bond,
            BondTerms terms,
            ValuationRequest request,
            BigDecimal marketYield) {
        DomainInvariants.requireNonNull(bond, "bond");
        DomainInvariants.requireNonNull(terms, "terms");
        DomainInvariants.requireNonNull(request, "request");
        DomainInvariants.requireNonNull(marketYield, "marketYield");

        if (!request.bondId().equals(bond.bondId())) {
            throw new DomainValidationException(
                    "ValuationRequest bondId (" + request.bondId()
                            + ") does not match Bond bondId (" + bond.bondId() + ")"
            );
        }

        LocalDate valuationDate = request.valuationDate();
        DomainInvariants.requireOnOrAfter(valuationDate, bond.issueDate(), "valuationDate", "issueDate");
        if (valuationDate.isAfter(bond.maturityDate())) {
            throw new DomainValidationException(
                    "valuationDate (" + valuationDate + ") must not be after bond maturityDate ("
                            + bond.maturityDate() + ")"
            );
        }

        int currencyScale = PricingPrecision.resolveCurrencyScale(bond.currency());
        List<CashFlow> schedule = scheduleGenerator.generateSchedule(bond, terms);

        PresentValueResult pvResult = presentValueCalculator.calculate(
                schedule,
                valuationDate,
                marketYield,
                request.dayCountConvention(),
                request.compoundingConvention()
        );

        BigDecimal unroundedDirty = pvResult.unroundedTotalPresentValue();
        BigDecimal unroundedAccrued = accruedInterestCalculator.calculateUnrounded(
                bond, terms, schedule, valuationDate
        );
        BigDecimal unroundedClean = unroundedDirty.subtract(unroundedAccrued);

        BigDecimal roundedDirty = PricingPrecision.roundMonetary(unroundedDirty, currencyScale);
        BigDecimal roundedAccrued = PricingPrecision.roundMonetary(unroundedAccrued, currencyScale);
        BigDecimal roundedClean = PricingPrecision.roundMonetary(unroundedClean, currencyScale);

        PricingResult pricingResult = new PricingResult(
                bond.bondId(),
                valuationDate,
                roundedClean,
                roundedDirty,
                roundedAccrued,
                bond.currency()
        );

        PricingTrace trace = new PricingTrace(
                bond.bondId(),
                valuationDate,
                marketYield,
                bond.currency(),
                request.dayCountConvention(),
                request.compoundingConvention(),
                pvResult.entries(),
                unroundedDirty,
                unroundedAccrued,
                unroundedClean
        );

        return new BondValuationResult(
                pricingResult,
                marketYield,
                pvResult.entries().size(),
                trace
        );
    }
}
