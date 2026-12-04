package com.bondx.api.dto.batch;

import com.bondx.engine.batch.BatchExecutionMode;
import com.bondx.engine.batch.BatchProcessingConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request DTO for batch bond pricing orchestration.
 */
public record BatchValuationRequest(
        @NotNull(message = "executionMode is required")
        BatchExecutionMode executionMode,

        boolean persistResults,

        @NotEmpty(message = "items must not be empty")
        @Size(max = BatchProcessingConfig.DEFAULT_MAX_BATCH_SIZE,
                message = "Batch size must not exceed " + BatchProcessingConfig.DEFAULT_MAX_BATCH_SIZE)
        @Valid
        List<BatchValuationItemRequest> items
) {
}
