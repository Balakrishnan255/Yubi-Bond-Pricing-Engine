package com.bondx.service;

import com.bondx.engine.marketdata.CsvMarketDataParser;
import com.bondx.engine.marketdata.CsvMarketDataParser.RawMarketDataRow;
import com.bondx.engine.marketdata.MarketDataImportValidator;
import com.bondx.engine.marketdata.MarketDataSnapshotFactory;
import com.bondx.engine.marketdata.YieldCurveBuilder;
import com.bondx.exception.BondXException;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.InterpolationMethod;
import com.bondx.model.market.MarketDataSnapshot;
import com.bondx.model.market.MarketObservation;
import com.bondx.model.market.YieldCurve;
import com.bondx.validation.DomainInvariants;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Coordinates CSV parsing, validation, immutable snapshot creation, thread-safe in-memory snapshot
 * retrieval, and yield-curve assembly. PostgreSQL persistence is deferred to Phase 11.
 */
@Service
public class MarketDataService {

    private final CsvMarketDataParser parser;
    private final MarketDataImportValidator validator;
    private final MarketDataSnapshotFactory snapshotFactory;
    private final YieldCurveBuilder yieldCurveBuilder;
    private final Map<String, MarketDataSnapshot> snapshots = new LinkedHashMap<>();

    public MarketDataService() {
        this(
                new CsvMarketDataParser(),
                new MarketDataImportValidator(),
                new MarketDataSnapshotFactory(),
                new YieldCurveBuilder()
        );
    }

    public MarketDataService(
            CsvMarketDataParser parser,
            MarketDataImportValidator validator,
            MarketDataSnapshotFactory snapshotFactory,
            YieldCurveBuilder yieldCurveBuilder) {
        this.parser = DomainInvariants.requireNonNull(parser, "parser");
        this.validator = DomainInvariants.requireNonNull(validator, "validator");
        this.snapshotFactory = DomainInvariants.requireNonNull(snapshotFactory, "snapshotFactory");
        this.yieldCurveBuilder = DomainInvariants.requireNonNull(yieldCurveBuilder, "yieldCurveBuilder");
    }

    /**
     * Parses, validates, and atomically stores an immutable {@link MarketDataSnapshot} from a CSV {@link Reader}.
     */
    public MarketDataSnapshot importCsv(String sourceFile, Reader reader) {
        List<RawMarketDataRow> rawRows = parser.parse(reader);
        List<MarketObservation> validated = validator.validate(rawRows);
        MarketDataSnapshot snapshot = snapshotFactory.createSnapshot(sourceFile, validated);

        synchronized (snapshots) {
            if (snapshots.containsKey(snapshot.snapshotId())) {
                throw new BondXException(
                        HttpStatus.CONFLICT,
                        "Duplicate snapshot identifier generated: " + snapshot.snapshotId()
                );
            }
            snapshots.put(snapshot.snapshotId(), snapshot);
        }

        return snapshot;
    }

    /**
     * Parses, validates, and stores an immutable {@link MarketDataSnapshot} from a UTF-8 CSV file path.
     */
    public MarketDataSnapshot importCsv(Path csvPath) {
        DomainInvariants.requireNonNull(csvPath, "csvPath");
        try (Reader reader = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8)) {
            return importCsv(csvPath.getFileName().toString(), reader);
        } catch (IOException ex) {
            throw new BondXException(
                    HttpStatus.BAD_REQUEST,
                    "Unable to read market data CSV file '" + csvPath + "': " + ex.getMessage()
            );
        }
    }

    /**
     * Looks up a snapshot by unique identifier.
     */
    public Optional<MarketDataSnapshot> findSnapshot(String snapshotId) {
        String normalizedId = DomainInvariants.requireNonBlank(snapshotId, "snapshotId");
        synchronized (snapshots) {
            return Optional.ofNullable(snapshots.get(normalizedId));
        }
    }

    /**
     * Retrieves a snapshot by unique identifier or throws {@link BondXException} with HTTP 404.
     */
    public MarketDataSnapshot getSnapshot(String snapshotId) {
        return findSnapshot(snapshotId)
                .orElseThrow(() -> new BondXException(
                        HttpStatus.NOT_FOUND,
                        "Market data snapshot not found: " + snapshotId
                ));
    }

    /**
     * Returns a defensive immutable list of all stored snapshots in insertion order.
     */
    public List<MarketDataSnapshot> listSnapshots() {
        synchronized (snapshots) {
            return List.copyOf(snapshots.values());
        }
    }

    /**
     * Builds a {@link YieldCurve} from an existing stored snapshot.
     */
    public YieldCurve buildYieldCurve(
            String snapshotId,
            String curveId,
            LocalDate curveDate,
            Currency currency,
            CompoundingConvention compoundingConvention,
            InterpolationMethod interpolationMethod) {
        MarketDataSnapshot snapshot = getSnapshot(snapshotId);
        return yieldCurveBuilder.buildFromSnapshot(
                curveId,
                curveDate,
                currency,
                compoundingConvention,
                interpolationMethod,
                snapshot
        );
    }
}
