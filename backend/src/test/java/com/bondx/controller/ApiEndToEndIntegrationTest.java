package com.bondx.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full HTTP-to-Controller-to-Service-to-Engine-to-H2 integration tests across all v1 endpoints.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ApiEndToEndIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void fullHttpEndToEndFlowThroughControllersServicesEnginesAndH2Persistence() throws Exception {
        // 1. Verify existing health endpoint remains intact
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        // 2. Create catalog bond (5Y 8% annual $10,000 benchmark)
        String createBondJson = """
                {
                  "bondId": "E2E-BENCH-5Y",
                  "name": "E2E 5Y Benchmark",
                  "issuer": "BondX Treasury",
                  "currency": "USD",
                  "faceValue": 10000.00,
                  "issueDate": "2025-01-01",
                  "maturityDate": "2030-01-01",
                  "terms": {
                    "couponRate": 0.08,
                    "couponFrequency": "ANNUAL",
                    "paymentRule": "REGULAR",
                    "dayCountConvention": "THIRTY_360_US",
                    "compoundingConvention": "ANNUAL",
                    "paymentFrequency": "ANNUAL"
                  }
                }
                """;

        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBondJson))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/bonds/E2E-BENCH-5Y")))
                .andExpect(jsonPath("$.bondId").value("E2E-BENCH-5Y"))
                .andExpect(jsonPath("$.issueDate").value("2025-01-01"));

        // Duplicate creation -> 409 Conflict
        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBondJson))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // Retrieve & paginated listing & update -> 200 OK
        mockMvc.perform(get("/api/v1/bonds/E2E-BENCH-5Y"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("E2E 5Y Benchmark"));

        mockMvc.perform(get("/api/v1/bonds").param("currency", "USD").param("page", "0").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].bondId").value("E2E-BENCH-5Y"));

        String updateBondJson = """
                {
                  "name": "E2E 5Y Benchmark Renamed",
                  "issuer": "BondX Treasury",
                  "currency": "USD",
                  "faceValue": 10000.00,
                  "issueDate": "2025-01-01",
                  "maturityDate": "2030-01-01",
                  "terms": {
                    "couponRate": 0.08,
                    "couponFrequency": "ANNUAL",
                    "paymentRule": "REGULAR",
                    "dayCountConvention": "THIRTY_360_US",
                    "compoundingConvention": "ANNUAL",
                    "paymentFrequency": "ANNUAL"
                  }
                }
                """;

        mockMvc.perform(put("/api/v1/bonds/E2E-BENCH-5Y")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBondJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("E2E 5Y Benchmark Renamed"));

        // Missing bond -> 404 Not Found
        mockMvc.perform(get("/api/v1/bonds/DOES-NOT-EXIST"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        // 3. Import market data CSV (multipart upload) + retrieve snapshots
        String csv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-10PCT,2025-01-01,E2E-BENCH-5Y,USD,2030-01-01,5Y,0.10
                """;
        MockMultipartFile csvFile = new MockMultipartFile(
                "file",
                "e2e-curve.csv",
                "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)
        );

        MvcResult importResult = mockMvc.perform(multipart("/api/v1/market-data/import").file(csvFile))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.observationCount").value(1))
                .andReturn();

        JsonNode snapshotJson = objectMapper.readTree(importResult.getResponse().getContentAsString());
        String snapshotId = snapshotJson.get("snapshotId").asText();

        mockMvc.perform(get("/api/v1/market-data/snapshots").param("page", "0").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].snapshotId").value(snapshotId));

        mockMvc.perform(get("/api/v1/market-data/snapshots/" + snapshotId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.observations[0].observationId").value("OBS-10PCT"));

        // Duplicate CSV import -> 409 Conflict
        mockMvc.perform(multipart("/api/v1/market-data/import").file(csvFile))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // 4. Value bond via snapshot quote and persist record -> exact benchmark 9241.84
        String valuationJson = """
                {
                  "bondId": "E2E-BENCH-5Y",
                  "valuationDate": "2025-01-01",
                  "snapshotId": "%s",
                  "marketDataReference": "OBS-10PCT",
                  "dayCountConvention": "THIRTY_360_US",
                  "compoundingConvention": "ANNUAL",
                  "persistRecord": true
                }
                """.formatted(snapshotId);

        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valuationJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valuationRecordId").isNotEmpty())
                .andExpect(content().string(containsString("\"cleanPrice\":9241.84")))
                .andExpect(content().string(containsString("\"dirtyPrice\":9241.84")))
                .andExpect(content().string(containsString("\"accruedInterest\":0.00")));

        // 5. Yield sensitivity analytics
        String sensitivityJson = """
                {
                  "valuationRequest": {
                    "bondId": "E2E-BENCH-5Y",
                    "valuationDate": "2025-01-01",
                    "marketYield": 0.10,
                    "dayCountConvention": "THIRTY_360_US",
                    "compoundingConvention": "ANNUAL",
                    "persistRecord": false
                  }
                }
                """;

        MvcResult sensResult = mockMvc.perform(post("/api/v1/analytics/sensitivity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sensitivityJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bondId").value("E2E-BENCH-5Y"))
                .andReturn();
        JsonNode sensNode = objectMapper.readTree(sensResult.getResponse().getContentAsString());
        assertThat(sensNode.get("macaulayDuration").decimalValue()).isPositive();
        assertThat(sensNode.get("modifiedDuration").decimalValue()).isPositive();
        assertThat(sensNode.get("dv01").decimalValue()).isPositive();
        assertThat(sensNode.get("convexity").decimalValue()).isPositive();

        // 6. Price elasticity analytics driven by live valuation dirty price
        String elasticityJson = """
                {
                  "valuationRequest": {
                    "bondId": "E2E-BENCH-5Y",
                    "valuationDate": "2025-01-01",
                    "marketYield": 0.10,
                    "dayCountConvention": "THIRTY_360_US",
                    "compoundingConvention": "ANNUAL",
                    "persistRecord": false
                  },
                  "referencePrice": 10000.00,
                  "referenceDemandQuantity": 1000.00,
                  "elasticityCoefficient": -1.50
                }
                """;

        MvcResult elastResult = mockMvc.perform(post("/api/v1/analytics/elasticity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(elasticityJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.elasticityRegime").value("ELASTIC"))
                .andReturn();
        JsonNode elastNode = objectMapper.readTree(elastResult.getResponse().getContentAsString());
        assertThat(elastNode.get("estimatedDemandQuantity").decimalValue())
                .isGreaterThan(elastNode.get("referenceDemandQuantity").decimalValue());

        // 7. Batch execution mixing valid and missing bond items + atomic audit persistence
        String batchJson = """
                {
                  "executionMode": "PARALLEL",
                  "persistResults": true,
                  "items": [
                    {
                      "correlationId": "E2E-OK",
                      "valuationRequest": {
                        "bondId": "E2E-BENCH-5Y",
                        "valuationDate": "2025-01-01",
                        "marketYield": 0.10,
                        "dayCountConvention": "THIRTY_360_US",
                        "compoundingConvention": "ANNUAL",
                        "persistRecord": false
                      }
                    },
                    {
                      "correlationId": "E2E-MISSING",
                      "valuationRequest": {
                        "bondId": "UNKNOWN-BOND",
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
                        .content(batchJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.persisted").value(true))
                .andExpect(jsonPath("$.totalCount").value(2))
                .andExpect(jsonPath("$.successCount").value(1))
                .andExpect(jsonPath("$.failureCount").value(1))
                .andExpect(jsonPath("$.results[0].correlationId").value("E2E-OK"))
                .andExpect(jsonPath("$.results[0].status").value("SUCCESS"))
                .andExpect(jsonPath("$.results[0].valuation.valuationRecordId").isNotEmpty())
                .andExpect(jsonPath("$.results[1].correlationId").value("E2E-MISSING"))
                .andExpect(jsonPath("$.results[1].status").value("FAILURE"))
                .andExpect(jsonPath("$.results[1].failureType").value("VALIDATION_ERROR"));

        // 8. Unmapped route returns sanitized JSON 404 (not 500)
        mockMvc.perform(get("/api/v1/nonexistent-route"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }
}
