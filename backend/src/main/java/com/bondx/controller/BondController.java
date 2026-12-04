package com.bondx.controller;

import com.bondx.api.dto.bond.BondResponse;
import com.bondx.api.dto.bond.BondSummaryResponse;
import com.bondx.api.dto.bond.CreateBondRequest;
import com.bondx.api.dto.bond.UpdateBondRequest;
import com.bondx.api.dto.common.PagedResponse;
import com.bondx.application.bond.BondApplicationService;
import com.bondx.validation.DomainInvariants;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/**
 * REST controller exposing catalog bond management endpoints under {@code /api/v1/bonds}.
 */
@RestController
@RequestMapping("/api/v1/bonds")
@Validated
public class BondController {

    private static final int MAX_PAGE_SIZE = 100;

    private final BondApplicationService bondService;

    public BondController(BondApplicationService bondService) {
        this.bondService = DomainInvariants.requireNonNull(bondService, "bondService");
    }

    /**
     * Creates and persists a new bond catalog entry.
     */
    @PostMapping
    public ResponseEntity<BondResponse> createBond(@Valid @RequestBody CreateBondRequest request) {
        BondResponse created = bondService.createBond(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{bondId}")
                .buildAndExpand(created.bondId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * Retrieves an existing bond by its unique identifier.
     */
    @GetMapping("/{bondId}")
    public ResponseEntity<BondResponse> getBond(
            @PathVariable
            @NotBlank(message = "bondId must not be blank")
            @Size(max = 64, message = "bondId must not exceed 64 characters")
            String bondId) {
        return ResponseEntity.ok(bondService.getBond(bondId));
    }

    /**
     * Lists persisted bonds using validated pagination parameters and optional currency or issuer filters.
     */
    @GetMapping
    public ResponseEntity<PagedResponse<BondSummaryResponse>> listBonds(
            @RequestParam(required = false)
            @Pattern(regexp = "^\\s*$|^[A-Z]{3}$", message = "currency must be a 3-letter uppercase ISO-4217 code")
            String currency,
            @RequestParam(required = false)
            @Size(max = 255, message = "issuer filter must not exceed 255 characters")
            String issuer,
            @RequestParam(defaultValue = "0")
            @Min(value = 0, message = "page must be greater than or equal to 0")
            int page,
            @RequestParam(defaultValue = "20")
            @Min(value = 1, message = "size must be greater than or equal to 1")
            @Max(value = MAX_PAGE_SIZE, message = "size must not exceed " + MAX_PAGE_SIZE)
            int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by("bondId").ascending());
        return ResponseEntity.ok(bondService.listBonds(currency, issuer, pageable));
    }

    /**
     * Updates an existing bond's attributes and contractual terms.
     */
    @PutMapping("/{bondId}")
    public ResponseEntity<BondResponse> updateBond(
            @PathVariable
            @NotBlank(message = "bondId must not be blank")
            @Size(max = 64, message = "bondId must not exceed 64 characters")
            String bondId,
            @Valid @RequestBody UpdateBondRequest request) {
        return ResponseEntity.ok(bondService.updateBond(bondId, request));
    }
}
