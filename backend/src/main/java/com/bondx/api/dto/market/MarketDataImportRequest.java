package com.bondx.api.dto.market;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request DTO representing raw CSV market data import content.
 */
public record MarketDataImportRequest(
        @NotBlank(message = "sourceFile must not be blank")
        @Size(max = 512, message = "sourceFile must not exceed 512 characters")
        String sourceFile,

        @NotBlank(message = "csvContent must not be blank")
        String csvContent
) {
}
