package com.bondx.api.dto.market;

import java.time.Instant;

/**
 * Lightweight API summary DTO for paginated snapshot listings.
 */
public record MarketDataSnapshotSummaryResponse(
        String snapshotId,
        Instant createdAt,
        String sourceFile,
        int observationCount,
        String contentHash
) {
}
