package com.bondx.engine.batch;

import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.ValuationRequest;
import com.bondx.validation.DomainInvariants;

/**
 * Immutable single bond valuation entry within a {@link BatchValuationRequest}.
 */
public record BatchValuationItem(
        String correlationId,
        Bond bond,
        BondTerms bondTerms,
        ValuationRequest valuationRequest,
        MarketData marketData
) {
    public BatchValuationItem {
        correlationId = DomainInvariants.requireNonBlank(correlationId, "correlationId");
        bond = DomainInvariants.requireNonNull(bond, "bond");
        bondTerms = DomainInvariants.requireNonNull(bondTerms, "bondTerms");
        valuationRequest = DomainInvariants.requireNonNull(valuationRequest, "valuationRequest");
    }

    /**
     * Convenience constructor when valuing directly via {@code valuationRequest.marketYield()}.
     */
    public BatchValuationItem(
            String correlationId,
            Bond bond,
            BondTerms bondTerms,
            ValuationRequest valuationRequest) {
        this(correlationId, bond, bondTerms, valuationRequest, null);
    }
}
