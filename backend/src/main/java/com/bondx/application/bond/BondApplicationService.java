package com.bondx.application.bond;

import com.bondx.api.dto.bond.BondResponse;
import com.bondx.api.dto.bond.BondSummaryResponse;
import com.bondx.api.dto.bond.BondTermsRequest;
import com.bondx.api.dto.bond.BondTermsResponse;
import com.bondx.api.dto.bond.CreateBondRequest;
import com.bondx.api.dto.bond.UpdateBondRequest;
import com.bondx.api.dto.common.PagedResponse;
import com.bondx.entity.BondEntity;
import com.bondx.entity.BondTermsEmbeddable;
import com.bondx.entity.CouponConfigurationEmbeddable;
import com.bondx.exception.BondXException;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.persistence.mapper.BondPersistenceMapper;
import com.bondx.repository.BondEntityRepository;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Currency;

/**
 * Application service managing persistent Bond catalog instruments and contractual terms.
 */
@Service
public class BondApplicationService {

    private final BondEntityRepository bondRepository;
    private final BondPersistenceMapper bondMapper;

    public BondApplicationService(
            BondEntityRepository bondRepository,
            BondPersistenceMapper bondMapper) {
        this.bondRepository = DomainInvariants.requireNonNull(bondRepository, "bondRepository");
        this.bondMapper = DomainInvariants.requireNonNull(bondMapper, "bondMapper");
    }

    /**
     * Validates and persists a new bond, rejecting duplicate {@code bondId} with HTTP 409 semantics.
     */
    @Transactional
    public BondResponse createBond(CreateBondRequest request) {
        DomainInvariants.requireNonNull(request, "createBondRequest");

        String normalizedId = DomainInvariants.requireNonBlank(request.bondId(), "bondId");
        if (bondRepository.existsById(normalizedId)) {
            throw new BondXException(
                    HttpStatus.CONFLICT,
                    "Bond with bondId '" + normalizedId + "' already exists"
            );
        }

        Bond bond = toDomainBond(
                normalizedId,
                request.name(),
                request.issuer(),
                request.currency(),
                request.faceValue(),
                request.issueDate(),
                request.maturityDate()
        );
        BondTerms terms = toDomainTerms(request.terms());

        BondEntity saved = bondRepository.save(bondMapper.toEntity(bond, terms));
        return toBondResponse(saved);
    }

    /**
     * Retrieves a persisted bond by its unique identifier.
     */
    @Transactional(readOnly = true)
    public BondResponse getBond(String bondId) {
        BondEntity entity = loadBondEntity(bondId);
        return toBondResponse(entity);
    }

    /**
     * Lists persisted bonds with optional currency or issuer substring filtering.
     */
    @Transactional(readOnly = true)
    public PagedResponse<BondSummaryResponse> listBonds(String currency, String issuer, Pageable pageable) {
        DomainInvariants.requireNonNull(pageable, "pageable");

        Page<BondEntity> page;
        if (currency != null && !currency.isBlank()) {
            Currency isoCurrency = parseIsoCurrency(currency);
            page = bondRepository.findByCurrency(isoCurrency.getCurrencyCode(), pageable);
        } else if (issuer != null && !issuer.isBlank()) {
            page = bondRepository.findByIssuerContainingIgnoreCase(issuer.trim(), pageable);
        } else {
            page = bondRepository.findAll(pageable);
        }

        return PagedResponse.from(page.map(this::toSummaryResponse));
    }

    /**
     * Safely updates an existing bond's attributes and terms after re-validating full domain invariants.
     */
    @Transactional
    public BondResponse updateBond(String bondId, UpdateBondRequest request) {
        DomainInvariants.requireNonNull(request, "updateBondRequest");
        BondEntity existing = loadBondEntity(bondId);

        Bond updatedBond = toDomainBond(
                existing.getBondId(),
                request.name(),
                request.issuer(),
                request.currency(),
                request.faceValue(),
                request.issueDate(),
                request.maturityDate()
        );
        BondTerms updatedTerms = toDomainTerms(request.terms());

        existing.setName(updatedBond.name());
        existing.setIssuer(updatedBond.issuer());
        existing.setCurrency(updatedBond.currency().getCurrencyCode());
        existing.setFaceValue(updatedBond.faceValue());
        existing.setIssueDate(updatedBond.issueDate());
        existing.setMaturityDate(updatedBond.maturityDate());
        existing.setBondTerms(new BondTermsEmbeddable(
                new CouponConfigurationEmbeddable(
                        updatedTerms.couponRate(),
                        updatedTerms.couponFrequency(),
                        updatedTerms.paymentRule()
                ),
                updatedTerms.dayCountConvention(),
                updatedTerms.compoundingConvention(),
                updatedTerms.paymentFrequency()
        ));

        BondEntity saved = bondRepository.save(existing);
        return toBondResponse(saved);
    }

    @Transactional(readOnly = true)
    public BondEntity loadBondEntity(String bondId) {
        String normalizedId = DomainInvariants.requireNonBlank(bondId, "bondId");
        return bondRepository.findById(normalizedId)
                .orElseThrow(() -> new BondXException(
                        HttpStatus.NOT_FOUND,
                        "Bond not found: " + normalizedId
                ));
    }

    private BondResponse toBondResponse(BondEntity entity) {
        Bond bond = bondMapper.toDomain(entity);
        BondTerms terms = bondMapper.toBondTerms(entity);
        return new BondResponse(
                bond.bondId(),
                bond.name(),
                bond.issuer(),
                bond.currency().getCurrencyCode(),
                bond.faceValue(),
                bond.issueDate(),
                bond.maturityDate(),
                new BondTermsResponse(
                        terms.couponRate(),
                        terms.couponFrequency(),
                        terms.paymentRule(),
                        terms.dayCountConvention(),
                        terms.compoundingConvention(),
                        terms.paymentFrequency()
                ),
                entity.getCreatedAt()
        );
    }

    private BondSummaryResponse toSummaryResponse(BondEntity entity) {
        Bond bond = bondMapper.toDomain(entity);
        BondTerms terms = bondMapper.toBondTerms(entity);
        return new BondSummaryResponse(
                bond.bondId(),
                bond.name(),
                bond.issuer(),
                bond.currency().getCurrencyCode(),
                bond.faceValue(),
                bond.issueDate(),
                bond.maturityDate(),
                terms.couponRate(),
                terms.couponFrequency()
        );
    }

    private static Bond toDomainBond(
            String bondId,
            String name,
            String issuer,
            String currencyCode,
            java.math.BigDecimal faceValue,
            java.time.LocalDate issueDate,
            java.time.LocalDate maturityDate) {
        return new Bond(
                bondId,
                name,
                issuer,
                parseIsoCurrency(currencyCode),
                faceValue,
                issueDate,
                maturityDate
        );
    }

    private static BondTerms toDomainTerms(BondTermsRequest req) {
        DomainInvariants.requireNonNull(req, "terms");
        CouponConfiguration coupon = new CouponConfiguration(
                req.couponRate(),
                req.couponFrequency(),
                req.paymentRule()
        );
        return new BondTerms(
                coupon,
                req.dayCountConvention(),
                req.compoundingConvention(),
                req.paymentFrequency()
        );
    }

    private static Currency parseIsoCurrency(String currencyCode) {
        String normalized = DomainInvariants.requireNonBlank(currencyCode, "currency");
        try {
            return Currency.getInstance(normalized);
        } catch (IllegalArgumentException ex) {
            throw new DomainValidationException("Unsupported ISO currency code: " + normalized);
        }
    }
}
