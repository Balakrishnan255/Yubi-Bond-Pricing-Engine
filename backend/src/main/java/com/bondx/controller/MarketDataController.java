package com.bondx.controller;

import com.bondx.api.dto.common.PagedResponse;
import com.bondx.api.dto.market.MarketDataImportRequest;
import com.bondx.api.dto.market.MarketDataSnapshotResponse;
import com.bondx.api.dto.market.MarketDataSnapshotSummaryResponse;
import com.bondx.application.market.MarketDataApplicationService;
import com.bondx.exception.BondXException;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * REST controller exposing market-data CSV import and snapshot retrieval under {@code /api/v1/market-data}.
 */
@RestController
@RequestMapping("/api/v1/market-data")
@Validated
public class MarketDataController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final String DEFAULT_UPLOAD_FILENAME = "market-data.csv";

    private final MarketDataApplicationService marketDataService;

    public MarketDataController(MarketDataApplicationService marketDataService) {
        this.marketDataService = DomainInvariants.requireNonNull(marketDataService, "marketDataService");
    }

    /**
     * Imports market data from a JSON payload carrying {@code sourceFile} and raw {@code csvContent}.
     */
    @PostMapping(value = "/import", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<MarketDataSnapshotResponse> importMarketDataJson(
            @Valid @RequestBody MarketDataImportRequest request) {
        MarketDataSnapshotResponse snapshot = marketDataService.importMarketData(request);
        return createdSnapshotResponse(snapshot);
    }

    /**
     * Imports market data from a multipart CSV upload, delegating parsing strictly to the existing service.
     */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MarketDataSnapshotResponse> importMarketDataMultipart(
            @RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new DomainValidationException("CSV file must not be empty");
        }
        String originalFilename = file.getOriginalFilename();
        String sourceFile = (originalFilename == null || originalFilename.isBlank())
                ? DEFAULT_UPLOAD_FILENAME
                : originalFilename.trim();
        if (sourceFile.length() > 512) {
            throw new DomainValidationException("sourceFile must not exceed 512 characters");
        }
        String csvContent;
        try {
            csvContent = new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new BondXException(HttpStatus.BAD_REQUEST, "Unable to read uploaded CSV file");
        }
        MarketDataSnapshotResponse snapshot = marketDataService.importMarketData(
                new MarketDataImportRequest(sourceFile, csvContent)
        );
        return createdSnapshotResponse(snapshot);
    }

    /**
     * Lists persisted market-data snapshots ordered newest-first.
     */
    @GetMapping("/snapshots")
    public ResponseEntity<PagedResponse<MarketDataSnapshotSummaryResponse>> listSnapshots(
            @RequestParam(defaultValue = "0")
            @Min(value = 0, message = "page must be greater than or equal to 0")
            int page,
            @RequestParam(defaultValue = "20")
            @Min(value = 1, message = "size must be greater than or equal to 1")
            @Max(value = MAX_PAGE_SIZE, message = "size must not exceed " + MAX_PAGE_SIZE)
            int size) {
        return ResponseEntity.ok(marketDataService.listSnapshots(PageRequest.of(page, size)));
    }

    /**
     * Retrieves a persisted market-data snapshot along with its ordered observations.
     */
    @GetMapping("/snapshots/{snapshotId}")
    public ResponseEntity<MarketDataSnapshotResponse> getSnapshot(
            @PathVariable
            @NotBlank(message = "snapshotId must not be blank")
            @Size(max = 128, message = "snapshotId must not exceed 128 characters")
            String snapshotId) {
        return ResponseEntity.ok(marketDataService.getSnapshot(snapshotId));
    }

    private ResponseEntity<MarketDataSnapshotResponse> createdSnapshotResponse(MarketDataSnapshotResponse snapshot) {
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/market-data/snapshots/{snapshotId}")
                .buildAndExpand(snapshot.snapshotId())
                .toUri();
        return ResponseEntity.created(location).body(snapshot);
    }
}
