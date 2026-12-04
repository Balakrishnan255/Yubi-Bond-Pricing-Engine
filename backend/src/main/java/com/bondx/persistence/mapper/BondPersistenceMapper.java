package com.bondx.persistence.mapper;

import com.bondx.entity.BondEntity;
import com.bondx.entity.BondTermsEmbeddable;
import com.bondx.entity.CouponConfigurationEmbeddable;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Currency;

/**
 * Explicit lossless mapper between immutable {@link Bond}/{@link BondTerms} domain records
 * and {@link BondEntity}. Performs zero financial calculations.
 */
@Component
public class BondPersistenceMapper {

    public BondEntity toEntity(Bond bond, BondTerms terms) {
        DomainInvariants.requireNonNull(bond, "bond");
        DomainInvariants.requireNonNull(terms, "terms");

        CouponConfigurationEmbeddable couponEmbeddable = new CouponConfigurationEmbeddable(
                terms.couponRate(),
                terms.couponFrequency(),
                terms.paymentRule()
        );
        BondTermsEmbeddable termsEmbeddable = new BondTermsEmbeddable(
                couponEmbeddable,
                terms.dayCountConvention(),
                terms.compoundingConvention(),
                terms.paymentFrequency()
        );

        return new BondEntity(
                bond.bondId(),
                bond.name(),
                bond.issuer(),
                bond.currency().getCurrencyCode(),
                bond.faceValue(),
                bond.issueDate(),
                bond.maturityDate(),
                termsEmbeddable,
                Instant.now()
        );
    }

    public Bond toDomain(BondEntity entity) {
        DomainInvariants.requireNonNull(entity, "bondEntity");
        return new Bond(
                entity.getBondId(),
                entity.getName(),
                entity.getIssuer(),
                parseCurrency(entity.getCurrency()),
                entity.getFaceValue(),
                entity.getIssueDate(),
                entity.getMaturityDate()
        );
    }

    public BondTerms toBondTerms(BondEntity entity) {
        DomainInvariants.requireNonNull(entity, "bondEntity");
        BondTermsEmbeddable terms = DomainInvariants.requireNonNull(entity.getBondTerms(), "bondEntity.bondTerms");
        CouponConfigurationEmbeddable coupon = DomainInvariants.requireNonNull(
                terms.getCouponConfiguration(), "bondEntity.bondTerms.couponConfiguration"
        );

        CouponConfiguration couponConfiguration = new CouponConfiguration(
                coupon.getCouponRate(),
                coupon.getCouponFrequency(),
                coupon.getPaymentRule()
        );

        return new BondTerms(
                couponConfiguration,
                terms.getDayCountConvention(),
                terms.getCompoundingConvention(),
                terms.getPaymentFrequency()
        );
    }

    static Currency parseCurrency(String currencyCode) {
        String normalized = DomainInvariants.requireNonBlank(currencyCode, "currency");
        try {
            return Currency.getInstance(normalized);
        } catch (IllegalArgumentException ex) {
            throw new DomainValidationException("Invalid ISO currency code in persistence record: " + normalized);
        }
    }
}
