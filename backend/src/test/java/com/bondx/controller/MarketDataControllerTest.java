package com.bondx.controller;

import com.bondx.api.dto.common.PagedResponse;
import com.bondx.api.dto.market.MarketDataImportRequest;
import com.bondx.api.dto.market.MarketDataSnapshotResponse;
import com.bondx.api.dto.market.MarketDataSnapshotSummaryResponse;
import com.bondx.api.dto.market.MarketObservationResponse;
import com.bondx.application.market.MarketDataApplicationService;
import com.bondx.engine.marketdata.MarketDataImportException;
import com.bondx.engine.marketdata.MarketDataRowError;
import com.bondx.exception.BondXException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MarketDataController.class)
class MarketDataControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MarketDataApplicationService marketDataService;

    @Test
    void importMarketDataJsonReturns201CreatedWithLocationAndExactValues() throws Exception {
        MarketDataSnapshotResponse snapshot = sampleSnapshot("SNAP-001");
        when(marketDataService.importMarketData(any(MarketDataImportRequest.class))).thenReturn(snapshot);

        String payload = """
                {
                  "sourceFile": "curve.csv",
                  "csvContent": "observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield\\nOBS-1,2025-01-01,UST-5Y,USD,2030-01-01,5Y,0.0450"
                }
                """;

        mockMvc.perform(post("/api/v1/market-data/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/market-data/snapshots/SNAP-001"))
                .andExpect(jsonPath("$.snapshotId").value("SNAP-001"))
                .andExpect(jsonPath("$.observationDates[0]").value("2025-01-01"))
                .andExpect(jsonPath("$.observations[0].observationDate").value("2025-01-01"))
                .andExpect(jsonPath("$.observations[0].maturityDate").value("2030-01-01"))
                .andExpect(content().string(containsString("\"yield\":0.0450")));
    }

    @Test
    void importMarketDataMultipartReturns201CreatedAndRejectsEmptyFile() throws Exception {
        MarketDataSnapshotResponse snapshot = sampleSnapshot("SNAP-MP");
        when(marketDataService.importMarketData(any(MarketDataImportRequest.class))).thenReturn(snapshot);

        MockMultipartFile csvFile = new MockMultipartFile(
                "file",
                "upload.csv",
                "text/csv",
                "observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield\nOBS-1,2025-01-01,UST-5Y,USD,2030-01-01,5Y,0.0450"
                        .getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/v1/market-data/import").file(csvFile))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/market-data/snapshots/SNAP-MP"))
                .andExpect(jsonPath("$.snapshotId").value("SNAP-MP"));

        verify(marketDataService).importMarketData(any(MarketDataImportRequest.class));

        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.csv", "text/csv", new byte[0]);
        mockMvc.perform(multipart("/api/v1/market-data/import").file(emptyFile))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("CSV file must not be empty"));
    }

    @Test
    void importMarketDataValidationAndDuplicateFailuresReturn400And409() throws Exception {
        mockMvc.perform(post("/api/v1/market-data/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceFile\":\"\",\"csvContent\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.sourceFile").exists())
                .andExpect(jsonPath("$.fieldErrors.csvContent").exists());

        verifyNoInteractions(marketDataService);

        when(marketDataService.importMarketData(any(MarketDataImportRequest.class)))
                .thenThrow(new MarketDataImportException(
                        "Invalid CSV",
                        List.of(new MarketDataRowError(2, "yield", "yield must be numeric"))
                ));

        mockMvc.perform(post("/api/v1/market-data/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceFile\":\"bad.csv\",\"csvContent\":\"bad\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Market data import validation failed"))
                .andExpect(jsonPath("$.fieldErrors['row[2].yield']").value("yield must be numeric"));

        when(marketDataService.importMarketData(any(MarketDataImportRequest.class)))
                .thenThrow(new BondXException(HttpStatus.CONFLICT, "Duplicate content hash"));

        mockMvc.perform(post("/api/v1/market-data/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceFile\":\"dup.csv\",\"csvContent\":\"header\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void snapshotListingAndRetrievalHandlePaginationAndMissingSnapshot() throws Exception {
        PagedResponse<MarketDataSnapshotSummaryResponse> paged = new PagedResponse<>(
                List.of(new MarketDataSnapshotSummaryResponse(
                        "SNAP-001",
                        Instant.parse("2025-01-01T12:00:00Z"),
                        "curve.csv",
                        1,
                        "abc123"
                )),
                0,
                20,
                1,
                1,
                true
        );
        when(marketDataService.listSnapshots(PageRequest.of(0, 20))).thenReturn(paged);
        when(marketDataService.getSnapshot("SNAP-001")).thenReturn(sampleSnapshot("SNAP-001"));
        when(marketDataService.getSnapshot("MISSING"))
                .thenThrow(new BondXException(HttpStatus.NOT_FOUND, "Market data snapshot not found: MISSING"));

        mockMvc.perform(get("/api/v1/market-data/snapshots"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].snapshotId").value("SNAP-001"))
                .andExpect(jsonPath("$.content[0].createdAt").value("2025-01-01T12:00:00Z"));

        mockMvc.perform(get("/api/v1/market-data/snapshots").param("size", "200"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.size").exists());

        mockMvc.perform(get("/api/v1/market-data/snapshots/SNAP-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.snapshotId").value("SNAP-001"));

        mockMvc.perform(get("/api/v1/market-data/snapshots/MISSING"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private static MarketDataSnapshotResponse sampleSnapshot(String snapshotId) {
        return new MarketDataSnapshotResponse(
                snapshotId,
                Instant.parse("2025-01-01T12:00:00Z"),
                "curve.csv",
                List.of(LocalDate.of(2025, 1, 1)),
                List.of(new MarketObservationResponse(
                        "OBS-1",
                        LocalDate.of(2025, 1, 1),
                        new BigDecimal("0.0450"),
                        "USD",
                        "UST-5Y",
                        LocalDate.of(2030, 1, 1),
                        "5Y"
                )),
                1,
                "sha256-hash"
        );
    }
}
