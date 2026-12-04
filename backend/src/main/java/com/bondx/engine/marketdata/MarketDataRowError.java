package com.bondx.engine.marketdata;

/**
 * Describes a single row-level validation failure encountered during market data import.
 *
 * @param rowNumber 1-based physical line number in the CSV source (header is row 1)
 * @param field     column or field name associated with the failure
 * @param message   human-readable explanation of the validation error
 */
public record MarketDataRowError(
        int rowNumber,
        String field,
        String message
) {
}
