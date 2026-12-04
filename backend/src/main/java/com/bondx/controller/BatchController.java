package com.bondx.controller;

import com.bondx.api.dto.batch.BatchValuationRequest;
import com.bondx.api.dto.batch.BatchValuationResponse;
import com.bondx.application.batch.BatchApplicationService;
import com.bondx.validation.DomainInvariants;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing batch bond valuation execution under {@code /api/v1/batches}.
 */
@RestController
@RequestMapping("/api/v1/batches")
public class BatchController {

    private final BatchApplicationService batchService;

    public BatchController(BatchApplicationService batchService) {
        this.batchService = DomainInvariants.requireNonNull(batchService, "batchService");
    }

    /**
     * Executes a sequential or parallel batch of independent bond valuations, returning ordered outcomes.
     */
    @PostMapping
    public ResponseEntity<BatchValuationResponse> executeBatch(@Valid @RequestBody BatchValuationRequest request) {
        return ResponseEntity.ok(batchService.executeBatch(request));
    }
}
