package com.bondx.engine.marketdata;

import java.util.List;

/**
 * Thrown when a market data CSV import fails validation under BondX's all-or-nothing import policy.
 */
public class MarketDataImportException extends IllegalArgumentException {

    private final List<MarketDataRowError> errors;

    public MarketDataImportException(String message, List<MarketDataRowError> errors) {
        super(formatMessage(message, errors));
        this.errors = List.copyOf(errors);
    }

    public List<MarketDataRowError> getErrors() {
        return errors;
    }

    private static String formatMessage(String message, List<MarketDataRowError> errors) {
        if (errors == null || errors.isEmpty()) {
            return message;
        }
        StringBuilder sb = new StringBuilder(message).append(":");
        for (MarketDataRowError error : errors) {
            sb.append(" [row ")
                    .append(error.rowNumber())
                    .append(" - ")
                    .append(error.field())
                    .append(": ")
                    .append(error.message())
                    .append("]");
        }
        return sb.toString();
    }
}
