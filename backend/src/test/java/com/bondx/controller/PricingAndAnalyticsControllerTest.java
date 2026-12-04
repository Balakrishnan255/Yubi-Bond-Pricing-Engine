package com.bondx.controller;

import com.bondx.api.dto.batch.BatchValuationItemResponse;
import com.bondx.api.dto.batch.BatchValuationRequest;
import com.bondx.api.dto.batch.BatchValuationResponse;
import com.bondx.api.dto.elasticity.DemandCalculationRequest;
import com.bondx.api.dto.elasticity.DemandCalculationResponse;
import com.bondx.api.dto.pricing.BondValuationRequest;
import com.bondx.api.dto.pricing.BondValuationResponse;
import com.bondx.api.dto.pricing.PricingTraceEntryResponse;
import com.bondx.api.dto.pricing.PricingTraceResponse;
import com.bondx.api.dto.sensitivity.YieldSensitivityRequest;
import com.bondx.api.dto.sensitivity.YieldSensitivityResponse;
import com.bondx.application.batch.BatchApplicationService;
import com.bondx.application.elasticity.ElasticityApplicationService;
import com.bondx.application.pricing.PricingApplicationService;
import com.bondx.application.sensitivity.SensitivityApplicationService;
import com.bondx.engine.batch.BatchExecutionMode;
import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchItemStatus;
import com.bondx.engine.elasticity.ElasticityRegime;
import com.bondx.exception.BondXException;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({
        PricingController.class,
        SensitivityController.class,
        ElasticityController.class,
        BatchController.class
})
class PricingAndAnalyticsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PricingApplicationService pricingService;

    @MockitoBean
    private SensitivityApplicationService sensitivityService;

    @MockitoBean
    private ElasticityApplicationService elasticityService;

    @MockitoBean
    private BatchApplicationService batchService;

    @Test
    void valuateBondReturns200OkAndHandlesValidationAndNotFoundErrors() throws Exception {
        UUID recordId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        BondValuationResponse valuation = sampleValuation(recordId);
        when(pricingService.priceBond(any(BondValuationRequest.class))).thenReturn(valuation);

        String validPayload = """
                {
                  "bondId": "BOND-5Y",
                  "valuationDate": "2025-01-01",
                  "marketYield": 0.10,
                  "dayCountConvention": "THIRTY_360_US",
                  "compoundingConvention": "ANNUAL",
                  "persistRecord": true
                }
                """;

        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valuationRecordId").value(recordId.toString()))
                .andExpect(jsonPath("$.bondId").value("BOND-5Y"))
                .andExpect(jsonPath("$.valuationDate").value("2025-01-01"))
                .andExpect(content().string(containsString("\"cleanPrice\":9241.84")))
                .andExpect(content().string(containsString("\"dirtyPrice\":9241.84")))
                .andExpect(content().string(containsString("\"accruedInterest\":0.00")))
                .andExpect(jsonPath("$.trace.entries[0].paymentDate").value("2026-01-01"));

        String invalidPayload = """
                {
                  "bondId": "",
                  "valuationDate": null,
                  "dayCountConvention": null,
                  "compoundingConvention": null,
                  "persistRecord": false
                }
                """;

        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.bondId").exists())
                .andExpect(jsonPath("$.fieldErrors.valuationDate").exists());

        when(pricingService.priceBond(any(BondValuationRequest.class)))
                .thenThrow(new DomainValidationException("Provide either marketYield or snapshotId + marketDataReference"));

        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Provide either marketYield or snapshotId + marketDataReference"));

        when(pricingService.priceBond(any(BondValuationRequest.class)))
                .thenThrow(new BondXException(HttpStatus.NOT_FOUND, "Bond not found: BOND-5Y"));

        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void sensitivityEndpointReturns200OkAndValidatesInput() throws Exception {
        YieldSensitivityResponse response = new YieldSensitivityResponse(
                "BOND-5Y",
                LocalDate.of(2025, 1, 1),
                "USD",
                new BigDecimal("0.10"),
                CompoundingConvention.ANNUAL,
                DayCountConvention.THIRTY_360_US,
                new BigDecimal("4.28390000"),
                new BigDecimal("3.89445455"),
                new BigDecimal("-3.59919300"),
                new BigDecimal("20.12340000"),
                new BigDecimal("9241.8426"),
                5,
                "NEGATIVE_PER_1BP_UP"
        );
        when(sensitivityService.analyzeSensitivity(any(YieldSensitivityRequest.class))).thenReturn(response);

        String validPayload = """
                {
                  "valuationRequest": {
                    "bondId": "BOND-5Y",
                    "valuationDate": "2025-01-01",
                    "marketYield": 0.10,
                    "dayCountConvention": "THIRTY_360_US",
                    "compoundingConvention": "ANNUAL",
                    "persistRecord": false
                  }
                }
                """;

        mockMvc.perform(post("/api/v1/analytics/sensitivity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bondId").value("BOND-5Y"))
                .andExpect(content().string(containsString("\"macaulayDuration\":4.28390000")))
                .andExpect(content().string(containsString("\"dv01\":-3.59919300")));

        mockMvc.perform(post("/api/v1/analytics/sensitivity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"valuationRequest\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.valuationRequest").exists());
    }

    @Test
    void elasticityEndpointReturns200OkAndRejectsInvalidElasticityRequests() throws Exception {
        DemandCalculationResponse response = new DemandCalculationResponse(
                new BigDecimal("100.00"),
                new BigDecimal("110.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("869.75"),
                new BigDecimal("10.00000000"),
                new BigDecimal("-13.02500000"),
                new BigDecimal("-15.00000000"),
                new BigDecimal("-1.50"),
                ElasticityRegime.ELASTIC,
                "DOWNWARD_SLOPING"
        );
        when(elasticityService.calculateDemand(any(DemandCalculationRequest.class))).thenReturn(response);

        String validPayload = """
                {
                  "proposedPrice": 110.00,
                  "referencePrice": 100.00,
                  "referenceDemandQuantity": 1000.00,
                  "elasticityCoefficient": -1.50
                }
                """;

        mockMvc.perform(post("/api/v1/analytics/elasticity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.elasticityRegime").value("ELASTIC"))
                .andExpect(content().string(containsString("\"estimatedDemandQuantity\":869.75")))
                .andExpect(content().string(containsString("\"priceChangePercentage\":10.00000000")));

        String positiveElasticity = """
                {
                  "proposedPrice": 110.00,
                  "referencePrice": 100.00,
                  "referenceDemandQuantity": 1000.00,
                  "elasticityCoefficient": 1.50
                }
                """;

        mockMvc.perform(post("/api/v1/analytics/elasticity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(positiveElasticity))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.elasticityCoefficient").exists());

        verify(elasticityService, times(1)).calculateDemand(any(DemandCalculationRequest.class));
        verifyNoMoreInteractions(elasticityService);
    }

    @Test
    void batchEndpointReturns200WithMixedItemResultsAndRejectsInvalidPayloads() throws Exception {
        UUID recordId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        BatchValuationResponse response = new BatchValuationResponse(
                "33333333-3333-3333-3333-333333333333",
                true,
                BatchExecutionMode.PARALLEL,
                4,
                1000,
                2,
                1,
                1,
                12L,
                Instant.parse("2025-01-01T12:00:00Z"),
                Instant.parse("2025-01-01T12:00:00Z"),
                List.of(
                        new BatchValuationItemResponse(
                                "CORR-1",
                                "BOND-5Y",
                                BatchItemStatus.SUCCESS,
                                null,
                                sampleValuation(recordId),
                                null
                        ),
                        new BatchValuationItemResponse(
                                "CORR-2",
                                "MISSING",
                                BatchItemStatus.FAILURE,
                                BatchFailureType.VALIDATION_ERROR,
                                null,
                                "Bond not found: MISSING"
                        )
                )
        );
        when(batchService.executeBatch(any(BatchValuationRequest.class))).thenReturn(response);

        String validPayload = """
                {
                  "executionMode": "PARALLEL",
                  "persistResults": true,
                  "items": [
                    {
                      "correlationId": "CORR-1",
                      "valuationRequest": {
                        "bondId": "BOND-5Y",
                        "valuationDate": "2025-01-01",
                        "marketYield": 0.10,
                        "dayCountConvention": "THIRTY_360_US",
                        "compoundingConvention": "ANNUAL",
                        "persistRecord": false
                      }
                    },
                    {
                      "correlationId": "CORR-2",
                      "valuationRequest": {
                        "bondId": "MISSING",
                        "valuationDate": "2025-01-01",
                        "marketYield": 0.10,
                        "dayCountConvention": "THIRTY_360_US",
                        "compoundingConvention": "ANNUAL",
                        "persistRecord": false
                      }
                    }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(2))
                .andExpect(jsonPath("$.successCount").value(1))
                .andExpect(jsonPath("$.failureCount").value(1))
                .andExpect(jsonPath("$.results[0].status").value("SUCCESS"))
                .andExpect(jsonPath("$.results[1].status").value("FAILURE"))
                .andExpect(jsonPath("$.results[1].failureType").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/v1/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"executionMode\":\"PARALLEL\",\"persistResults\":false,\"items\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.items").exists());

        when(batchService.executeBatch(any(BatchValuationRequest.class)))
                .thenThrow(new DomainValidationException("Duplicate correlationId in batch request: CORR-1"));

        mockMvc.perform(post("/api/v1/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Duplicate correlationId in batch request: CORR-1"));
    }

    private static BondValuationResponse sampleValuation(UUID recordId) {
        return new BondValuationResponse(
                recordId,
                "BOND-5Y",
                LocalDate.of(2025, 1, 1),
                "USD",
                new BigDecimal("9241.84"),
                new BigDecimal("9241.84"),
                new BigDecimal("0.00"),
                new BigDecimal("0.10"),
                5,
                new PricingTraceResponse(
                        "BOND-5Y",
                        LocalDate.of(2025, 1, 1),
                        new BigDecimal("0.10"),
                        "USD",
                        DayCountConvention.THIRTY_360_US,
                        CompoundingConvention.ANNUAL,
                        List.of(new PricingTraceEntryResponse(
                                LocalDate.of(2025, 1, 1),
                                LocalDate.of(2026, 1, 1),
                                LocalDate.of(2026, 1, 1),
                                new BigDecimal("800.00"),
                                BigDecimal.ZERO,
                                new BigDecimal("800.00"),
                                new BigDecimal("1.0"),
                                new BigDecimal("0.9090909091"),
                                new BigDecimal("727.27272727")
                        )),
                        new BigDecimal("9241.8426"),
                        new BigDecimal("0"),
                        new BigDecimal("9241.8426")
                )
        );
    }
}
