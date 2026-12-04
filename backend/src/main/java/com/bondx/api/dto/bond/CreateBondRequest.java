package com.bondx.api.dto.bond;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Request DTO for creating and persisting a new catalog bond instrument.
 */
public record CreateBondRequest(
        @NotBlank(message = "bondId must not be blank")
        @Size(max = 64, message = "bondId must not exceed 64 characters")
        String bondId,

        @NotBlank(message = "name must not be blank")
        @Size(max = 255, message = "name must not exceed 255 characters")
        String name,

        @NotBlank(message = "issuer must not be blank")
        @Size(max = 255, message = "issuer must not exceed 255 characters")
        String issuer,

        @NotBlank(message = "currency must not be blank")
        @Pattern(regexp = "^[A-Z]{3}$", message = "currency must be a 3-letter uppercase ISO-4217 code")
        String currency,

        @NotNull(message = "faceValue is required")
        @DecimalMin(value = "0.0", inclusive = false, message = "faceValue must be strictly positive")
        BigDecimal faceValue,

        @NotNull(message = "issueDate is required")
        LocalDate issueDate,

        @NotNull(message = "maturityDate is required")
        LocalDate maturityDate,

        @NotNull(message = "terms are required")
        @Valid
        BondTermsRequest terms
) {
}
