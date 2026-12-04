package com.bondx.model.market;

import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Immutable point-in-time snapshot of validated market observations.
 * Distinguishes {@code createdAt} (snapshot creation timestamp) from the underlying
 * market {@code observationDates} and identifies content deterministically via {@code contentHash}.
 */
public record MarketDataSnapshot(
        String snapshotId,
        Instant createdAt,
        String sourceFile,
        SortedSet<LocalDate> observationDates,
        List<MarketObservation> observations,
        int observationCount,
        String contentHash
) {
    public MarketDataSnapshot {
        snapshotId = DomainInvariants.requireNonBlank(snapshotId, "snapshotId");
        createdAt = DomainInvariants.requireNonNull(createdAt, "createdAt");
        sourceFile = DomainInvariants.requireNonBlank(sourceFile, "sourceFile");
        DomainInvariants.requireNonEmpty(observationDates, "observationDates");
        DomainInvariants.requireNonEmpty(observations, "observations");
        contentHash = DomainInvariants.requireNonBlank(contentHash, "contentHash");

        observations = List.copyOf(observations);
        observationDates = Collections.unmodifiableSortedSet(new TreeSet<>(observationDates));

        if (observationCount != observations.size()) {
            throw new DomainValidationException(
                    "observationCount must match observations.size()"
            );
        }
    }
}
