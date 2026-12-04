package com.bondx.engine.marketdata;

import com.bondx.engine.marketdata.CsvMarketDataParser.RawMarketDataRow;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.MarketObservation;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validates parsed CSV market-data rows and converts them into immutable {@link MarketObservation} instances.
 * <p>
 * Uses an all-or-nothing policy: every row is validated, all errors are collected with
 * 1-based row numbers, and any failure rejects the entire import without silently dropping rows.
 */
public class MarketDataImportValidator {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final Pattern TENOR_PATTERN = Pattern.compile("^([1-9][0-9]*)([DWMY])$");

    private record ObservationKey(
            LocalDate observationDate,
            String instrumentId,
            Currency currency,
            LocalDate maturityDate
    ) {
    }

    /**
     * Validates all rows and returns immutable {@link MarketObservation} records.
     *
     * @throws MarketDataImportException if one or more rows fail validation
     */
    public List<MarketObservation> validate(List<RawMarketDataRow> rawRows) {
        if (rawRows == null || rawRows.isEmpty()) {
            throw new MarketDataImportException(
                    "No market data rows to validate",
                    List.of(new MarketDataRowError(1, "csv", "At least one observation row is required"))
            );
        }

        List<MarketObservation> observations = new ArrayList<>(rawRows.size());
        List<MarketDataRowError> errors = new ArrayList<>();
        Map<String, Integer> seenIds = new HashMap<>();
        Map<ObservationKey, Integer> seenKeys = new HashMap<>();

        for (RawMarketDataRow row : rawRows) {
            int rowErrorsBefore = errors.size();

            String observationId = requireField(row.observationId(), row.rowNumber(), "observation_id", errors);
            LocalDate observationDate = parseRequiredDate(row.observationDate(), row.rowNumber(), "observation_date", errors);
            String instrumentId = requireField(row.instrumentId(), row.rowNumber(), "instrument_id", errors);
            Currency currency = parseRequiredCurrency(row.currency(), row.rowNumber(), errors);
            BigDecimal yield = parseRequiredYield(row.yield(), row.rowNumber(), errors);

            LocalDate explicitMaturity = parseOptionalDate(row.maturityDate(), row.rowNumber(), "maturity_date", errors);
            String tenor = normalizeOptionalTenor(row.tenor(), row.rowNumber(), errors);

            LocalDate effectiveMaturity = resolveMaturityDate(
                    row.rowNumber(),
                    observationDate,
                    explicitMaturity,
                    tenor,
                    errors
            );

            if (observationId != null) {
                Integer previousRow = seenIds.putIfAbsent(observationId, row.rowNumber());
                if (previousRow != null) {
                    errors.add(new MarketDataRowError(
                            row.rowNumber(),
                            "observation_id",
                            "Duplicate observation_id '" + observationId + "' (first seen at row " + previousRow + ")"
                    ));
                }
            }

            if (observationDate != null && instrumentId != null && currency != null) {
                ObservationKey key = new ObservationKey(observationDate, instrumentId, currency, effectiveMaturity);
                Integer previousRow = seenKeys.putIfAbsent(key, row.rowNumber());
                if (previousRow != null) {
                    errors.add(new MarketDataRowError(
                            row.rowNumber(),
                            "observation",
                            "Duplicate observation for (observation_date=" + observationDate
                                    + ", instrument_id=" + instrumentId
                                    + ", currency=" + currency.getCurrencyCode()
                                    + ", maturity_date=" + effectiveMaturity
                                    + ") first seen at row " + previousRow
                    ));
                }
            }

            if (errors.size() == rowErrorsBefore) {
                try {
                    MarketData marketData = new MarketData(
                            observationId,
                            observationDate,
                            yield,
                            currency,
                            instrumentId
                    );
                    observations.add(new MarketObservation(marketData, effectiveMaturity, tenor));
                } catch (DomainValidationException ex) {
                    errors.add(new MarketDataRowError(row.rowNumber(), "domain", ex.getMessage()));
                }
            }
        }

        if (!errors.isEmpty()) {
            throw new MarketDataImportException(
                    "Market data CSV import failed with " + errors.size() + " validation error(s)",
                    errors
            );
        }

        return List.copyOf(observations);
    }

    private static String requireField(
            String value,
            int rowNumber,
            String field,
            List<MarketDataRowError> errors) {
        if (value == null || value.isBlank()) {
            errors.add(new MarketDataRowError(rowNumber, field, "Mandatory field is missing or blank"));
            return null;
        }
        return value.trim();
    }

    private static LocalDate parseRequiredDate(
            String value,
            int rowNumber,
            String field,
            List<MarketDataRowError> errors) {
        String trimmed = requireField(value, rowNumber, field, errors);
        if (trimmed == null) {
            return null;
        }
        return parseIsoDate(trimmed, rowNumber, field, errors);
    }

    private static LocalDate parseOptionalDate(
            String value,
            int rowNumber,
            String field,
            List<MarketDataRowError> errors) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return parseIsoDate(value.trim(), rowNumber, field, errors);
    }

    private static LocalDate parseIsoDate(
            String value,
            int rowNumber,
            String field,
            List<MarketDataRowError> errors) {
        try {
            return LocalDate.parse(value, DATE_FORMAT);
        } catch (DateTimeParseException ex) {
            errors.add(new MarketDataRowError(
                    rowNumber,
                    field,
                    "Invalid date '" + value + "'; expected valid ISO-8601 format yyyy-MM-dd"
            ));
            return null;
        }
    }

    private static Currency parseRequiredCurrency(
            String value,
            int rowNumber,
            List<MarketDataRowError> errors) {
        String trimmed = requireField(value, rowNumber, "currency", errors);
        if (trimmed == null) {
            return null;
        }
        if (trimmed.length() != 3 || !trimmed.equals(trimmed.toUpperCase())) {
            errors.add(new MarketDataRowError(
                    rowNumber,
                    "currency",
                    "Invalid ISO currency code '" + trimmed + "'; expected 3-letter uppercase code"
            ));
            return null;
        }
        try {
            return Currency.getInstance(trimmed);
        } catch (IllegalArgumentException ex) {
            errors.add(new MarketDataRowError(
                    rowNumber,
                    "currency",
                    "Unknown ISO currency code '" + trimmed + "'"
            ));
            return null;
        }
    }

    private static BigDecimal parseRequiredYield(
            String value,
            int rowNumber,
            List<MarketDataRowError> errors) {
        String trimmed = requireField(value, rowNumber, "yield", errors);
        if (trimmed == null) {
            return null;
        }
        try {
            return new BigDecimal(trimmed);
        } catch (NumberFormatException ex) {
            errors.add(new MarketDataRowError(
                    rowNumber,
                    "yield",
                    "Invalid decimal yield '" + trimmed + "'"
            ));
            return null;
        }
    }

    private static String normalizeOptionalTenor(
            String value,
            int rowNumber,
            List<MarketDataRowError> errors) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase();
        if (!TENOR_PATTERN.matcher(normalized).matches()) {
            errors.add(new MarketDataRowError(
                    rowNumber,
                    "tenor",
                    "Invalid tenor '" + value + "'; expected <positive integer><D|W|M|Y> (e.g. 6M, 2Y)"
            ));
            return null;
        }
        return normalized;
    }

    private static LocalDate resolveMaturityDate(
            int rowNumber,
            LocalDate observationDate,
            LocalDate explicitMaturity,
            String tenor,
            List<MarketDataRowError> errors) {
        LocalDate tenorDerived = null;
        if (tenor != null && observationDate != null) {
            tenorDerived = addTenor(observationDate, tenor);
        }

        if (explicitMaturity != null && observationDate != null && !explicitMaturity.isAfter(observationDate)) {
            errors.add(new MarketDataRowError(
                    rowNumber,
                    "maturity_date",
                    "maturity_date (" + explicitMaturity + ") must be after observation_date (" + observationDate + ")"
            ));
        }

        if (explicitMaturity != null && tenorDerived != null && !explicitMaturity.equals(tenorDerived)) {
            errors.add(new MarketDataRowError(
                    rowNumber,
                    "maturity_date",
                    "maturity_date (" + explicitMaturity + ") conflicts with tenor " + tenor
                            + " (resolved to " + tenorDerived + ")"
            ));
        }

        return explicitMaturity != null ? explicitMaturity : tenorDerived;
    }

    private static LocalDate addTenor(LocalDate baseDate, String tenor) {
        Matcher matcher = TENOR_PATTERN.matcher(tenor);
        if (!matcher.matches()) {
            throw new IllegalStateException("Unexpected tenor format: " + tenor);
        }
        long amount = Long.parseLong(matcher.group(1));
        return switch (matcher.group(2)) {
            case "D" -> baseDate.plusDays(amount);
            case "W" -> baseDate.plusWeeks(amount);
            case "M" -> baseDate.plusMonths(amount);
            case "Y" -> baseDate.plusYears(amount);
            default -> throw new IllegalStateException("Unsupported tenor unit: " + matcher.group(2));
        };
    }
}
