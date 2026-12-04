package com.bondx.engine.marketdata;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java parser for BondX market-data CSV streams.
 * <p>
 * Responsibilities are strictly limited to structural CSV parsing, header verification,
 * and preserving 1-based physical row numbers for downstream validation reporting.
 */
public class CsvMarketDataParser {

    public static final String COL_OBSERVATION_ID = "observation_id";
    public static final String COL_OBSERVATION_DATE = "observation_date";
    public static final String COL_INSTRUMENT_ID = "instrument_id";
    public static final String COL_CURRENCY = "currency";
    public static final String COL_MATURITY_DATE = "maturity_date";
    public static final String COL_TENOR = "tenor";
    public static final String COL_YIELD = "yield";

    private static final Set<String> REQUIRED_BASE_COLUMNS = Set.of(
            COL_OBSERVATION_ID,
            COL_OBSERVATION_DATE,
            COL_INSTRUMENT_ID,
            COL_CURRENCY,
            COL_YIELD
    );

    /**
     * Raw parsed row retaining its 1-based CSV row number and trimmed field values.
     */
    public record RawMarketDataRow(
            int rowNumber,
            String observationId,
            String observationDate,
            String instrumentId,
            String currency,
            String maturityDate,
            String tenor,
            String yield
    ) {
    }

    /**
     * Parses CSV content from a {@link Reader} and checks required header structure.
     *
     * @throws MarketDataImportException if the CSV is empty, missing required columns, or has structural row mismatches
     */
    public List<RawMarketDataRow> parse(Reader reader) {
        if (reader == null) {
            throw new MarketDataImportException(
                    "CSV input is required",
                    List.of(new MarketDataRowError(1, "csv", "Reader must not be null"))
            );
        }

        try (BufferedReader buffered = new BufferedReader(reader)) {
            Map<String, Integer> headerIndex = null;
            int headerColumnCount = 0;
            List<RawMarketDataRow> rows = new ArrayList<>();
            List<MarketDataRowError> structuralErrors = new ArrayList<>();

            String line;
            int lineNumber = 0;
            while ((line = buffered.readLine()) != null) {
                lineNumber++;
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }

                List<String> cells = splitCsvLine(line, lineNumber, structuralErrors);
                if (headerIndex == null) {
                    headerColumnCount = cells.size();
                    headerIndex = parseHeader(cells, lineNumber);
                    continue;
                }

                if (cells.size() != headerColumnCount) {
                    structuralErrors.add(new MarketDataRowError(
                            lineNumber,
                            "row",
                            "Expected " + headerColumnCount + " columns but found " + cells.size()
                    ));
                    continue;
                }

                rows.add(new RawMarketDataRow(
                        lineNumber,
                        cell(cells, headerIndex, COL_OBSERVATION_ID),
                        cell(cells, headerIndex, COL_OBSERVATION_DATE),
                        cell(cells, headerIndex, COL_INSTRUMENT_ID),
                        cell(cells, headerIndex, COL_CURRENCY),
                        cell(cells, headerIndex, COL_MATURITY_DATE),
                        cell(cells, headerIndex, COL_TENOR),
                        cell(cells, headerIndex, COL_YIELD)
                ));
            }

            if (headerIndex == null) {
                throw new MarketDataImportException(
                        "CSV file is empty",
                        List.of(new MarketDataRowError(1, "csv", "No header row found"))
                );
            }

            if (!structuralErrors.isEmpty()) {
                throw new MarketDataImportException(
                        "CSV structural validation failed",
                        structuralErrors
                );
            }

            if (rows.isEmpty()) {
                throw new MarketDataImportException(
                        "CSV contains no data rows",
                        List.of(new MarketDataRowError(1, "csv", "At least one observation row is required"))
                );
            }

            return List.copyOf(rows);
        } catch (IOException ex) {
            throw new MarketDataImportException(
                    "Failed to read CSV input: " + ex.getMessage(),
                    List.of(new MarketDataRowError(1, "csv", ex.getMessage()))
            );
        }
    }

    private Map<String, Integer> parseHeader(List<String> cells, int rowNumber) {
        Map<String, Integer> indexMap = new LinkedHashMap<>();
        List<MarketDataRowError> headerErrors = new ArrayList<>();

        for (int i = 0; i < cells.size(); i++) {
            String colName = cells.get(i).trim().toLowerCase(Locale.ROOT);
            if (colName.isEmpty()) {
                headerErrors.add(new MarketDataRowError(rowNumber, "header", "Empty column name at index " + i));
                continue;
            }
            if (indexMap.putIfAbsent(colName, i) != null) {
                headerErrors.add(new MarketDataRowError(rowNumber, colName, "Duplicate header column: " + colName));
            }
        }

        for (String required : REQUIRED_BASE_COLUMNS) {
            if (!indexMap.containsKey(required)) {
                headerErrors.add(new MarketDataRowError(
                        rowNumber,
                        required,
                        "Missing required column: " + required
                ));
            }
        }

        if (!indexMap.containsKey(COL_MATURITY_DATE) && !indexMap.containsKey(COL_TENOR)) {
            headerErrors.add(new MarketDataRowError(
                    rowNumber,
                    COL_MATURITY_DATE,
                    "Missing maturity column: at least one of maturity_date or tenor is required"
            ));
        }

        if (!headerErrors.isEmpty()) {
            throw new MarketDataImportException("Invalid CSV header", headerErrors);
        }

        return indexMap;
    }

    private static String cell(List<String> cells, Map<String, Integer> headerIndex, String column) {
        Integer idx = headerIndex.get(column);
        if (idx == null || idx >= cells.size()) {
            return "";
        }
        return cells.get(idx).trim();
    }

    private static List<String> splitCsvLine(
            String line,
            int rowNumber,
            List<MarketDataRowError> errors) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == ',' && !inQuotes) {
                tokens.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }

        if (inQuotes) {
            errors.add(new MarketDataRowError(rowNumber, "row", "Unclosed quote in CSV row"));
        }

        tokens.add(current.toString());
        return tokens;
    }
}
