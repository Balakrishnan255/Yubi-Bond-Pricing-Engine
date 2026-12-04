package com.bondx.engine.marketdata;

import com.bondx.model.market.MarketData;
import com.bondx.model.market.MarketDataSnapshot;
import com.bondx.model.market.MarketObservation;
import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Pure Java factory producing immutable {@link MarketDataSnapshot} instances with
 * order-independent deterministic SHA-256 content hashes.
 */
public class MarketDataSnapshotFactory {

    private static final String FIELD_SEPARATOR = "\u001F";
    private static final String RECORD_SEPARATOR = "\u001E";

    private static final Comparator<MarketObservation> CANONICAL_OBSERVATION_ORDER =
            Comparator.comparing((MarketObservation o) -> o.marketData().observationDate())
                    .thenComparing(o -> o.marketData().currency().getCurrencyCode())
                    .thenComparing(
                            o -> o.marketData().instrumentReference(),
                            Comparator.nullsFirst(String::compareTo)
                    )
                    .thenComparing(
                            MarketObservation::maturityDate,
                            Comparator.nullsFirst(LocalDate::compareTo)
                    )
                    .thenComparing(
                            MarketObservation::tenor,
                            Comparator.nullsFirst(String::compareTo)
                    )
                    .thenComparing(o -> o.marketData().yield(), BigDecimal::compareTo)
                    .thenComparing(o -> o.marketData().observationId());

    private final Clock clock;

    public MarketDataSnapshotFactory() {
        this(Clock.systemUTC());
    }

    public MarketDataSnapshotFactory(Clock clock) {
        this.clock = DomainInvariants.requireNonNull(clock, "clock");
    }

    /**
     * Builds an immutable snapshot from validated observations.
     */
    public MarketDataSnapshot createSnapshot(String sourceFile, List<MarketObservation> observations) {
        String normalizedSource = DomainInvariants.requireNonBlank(sourceFile, "sourceFile");
        DomainInvariants.requireNonEmpty(observations, "observations");

        List<MarketObservation> immutableObservations = List.copyOf(observations);
        SortedSet<LocalDate> observationDates = new TreeSet<>();
        for (MarketObservation observation : immutableObservations) {
            DomainInvariants.requireNonNull(observation, "observations element");
            observationDates.add(observation.marketData().observationDate());
        }

        String snapshotId = UUID.randomUUID().toString();
        Instant createdAt = Instant.now(clock);
        String contentHash = computeContentHash(immutableObservations);

        return new MarketDataSnapshot(
                snapshotId,
                createdAt,
                normalizedSource,
                observationDates,
                immutableObservations,
                immutableObservations.size(),
                contentHash
        );
    }

    /**
     * Computes a deterministic SHA-256 digest over canonically sorted observation content,
     * independent of CSV row order, snapshot ID, creation timestamp, or trailing decimal zeros.
     */
    public static String computeContentHash(List<MarketObservation> observations) {
        DomainInvariants.requireNonEmpty(observations, "observations");
        List<MarketObservation> sortedObservations = observations.stream()
                .map(obs -> DomainInvariants.requireNonNull(obs, "observations element"))
                .sorted(CANONICAL_OBSERVATION_ORDER)
                .toList();

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (MarketObservation observation : sortedObservations) {
                MarketData md = observation.marketData();
                String canonicalRow = String.join(
                        FIELD_SEPARATOR,
                        md.observationId(),
                        md.observationDate().toString(),
                        md.instrumentReference() == null ? "" : md.instrumentReference(),
                        md.currency().getCurrencyCode(),
                        observation.maturityDate() == null ? "" : observation.maturityDate().toString(),
                        observation.tenor() == null ? "" : observation.tenor(),
                        canonicalDecimal(md.yield())
                ) + RECORD_SEPARATOR;
                digest.update(canonicalRow.getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", ex);
        }
    }

    private static String canonicalDecimal(BigDecimal value) {
        BigDecimal normalized = value.stripTrailingZeros();
        if (normalized.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        return normalized.toPlainString();
    }
}
