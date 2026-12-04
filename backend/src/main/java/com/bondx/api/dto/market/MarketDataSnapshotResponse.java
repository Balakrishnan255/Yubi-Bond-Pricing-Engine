package com.bondx.api.dto.market;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Detailed API response DTO representing an immutable imported market data snapshot.
 */
public record MarketDataSnapshotResponse(
        String snapshotId,
        Instant createdAt,
        String sourceFile,
        List<LocalDate> observationDates,
        List<MarketObservationResponse> observations,
        int observationCount,
        String contentHash
) {
}
