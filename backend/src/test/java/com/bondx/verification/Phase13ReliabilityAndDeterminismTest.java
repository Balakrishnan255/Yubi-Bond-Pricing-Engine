package com.bondx.verification;

import com.bondx.api.dto.batch.BatchValuationItemRequest;
import com.bondx.api.dto.batch.BatchValuationRequest;
import com.bondx.api.dto.pricing.BondValuationRequest;
import com.bondx.engine.batch.BatchBondPricingEngine;
import com.bondx.engine.batch.BatchExecutionMode;
import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchItemStatus;
import com.bondx.engine.batch.BatchProcessingConfig;
import com.bondx.engine.batch.BatchValuationItem;
import com.bondx.engine.batch.BatchValuationItemResult;
import com.bondx.engine.elasticity.ElasticityRegime;
import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.model.market.ValuationRequest;
import com.bondx.validation.DomainValidationException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 13.3 verification suite covering end-to-end financial correctness across HTTP/services/engines,
 * multi-threaded determinism, order-permutation invariance, failure isolation & extreme edge conditions,
 * and end-to-end sample workflow timing against the 3-minute requirement.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Phase13ReliabilityAndDeterminismTest {

    private static final Currency USD = Currency.getInstance("USD");
    private static final MathContext REF_MC = new MathContext(50, RoundingMode.HALF_EVEN);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void endToEndFinancialCorrectnessIncludingMidPeriodZeroCouponAndMaturityEdgeCases() throws Exception {
        // 1. Mid-period 3Y 6% semiannual $1,000 bond (issued 2025-01-15, valued 2026-04-15 -> 2025-07-15 & 2026-01-15 paid!)
        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-MID-3Y",
                                  "name": "Phase13 Mid-Period 3Y",
                                  "issuer": "BondX Treasury",
                                  "currency": "USD",
                                  "faceValue": 1000.00,
                                  "issueDate": "2025-01-15",
                                  "maturityDate": "2028-01-15",
                                  "terms": {
                                    "couponRate": 0.06,
                                    "couponFrequency": "SEMIANNUAL",
                                    "paymentRule": "REGULAR",
                                    "dayCountConvention": "THIRTY_360_US",
                                    "compoundingConvention": "SEMIANNUAL",
                                    "paymentFrequency": "SEMIANNUAL"
                                  }
                                }
                                """))
                .andExpect(status().isCreated());

        // 2. Zero-coupon 2Y $1,000 bond
        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-ZERO-2Y",
                                  "name": "Phase13 Zero Coupon 2Y",
                                  "issuer": "BondX Treasury",
                                  "currency": "USD",
                                  "faceValue": 1000.00,
                                  "issueDate": "2025-01-01",
                                  "maturityDate": "2027-01-01",
                                  "terms": {
                                    "couponRate": 0.00,
                                    "couponFrequency": "ANNUAL",
                                    "paymentRule": "REGULAR",
                                    "dayCountConvention": "THIRTY_360_US",
                                    "compoundingConvention": "ANNUAL",
                                    "paymentFrequency": "ANNUAL"
                                  }
                                }
                                """))
                .andExpect(status().isCreated());

        // 3. Import market data CSV & verify snapshot metadata + quotes
        MvcResult snapRes = mockMvc.perform(post("/api/v1/market-data/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceFile": "phase13-curve.csv",
                                  "csvContent": "observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield\\nP13-OBS-06,2026-04-15,P13-MID-3Y,USD,2028-01-15,,0.06\\nP13-OBS-ZERO,2025-01-01,P13-ZERO-2Y,USD,2027-01-01,2Y,0.05"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String snapshotId = objectMapper.readTree(snapRes.getResponse().getContentAsString())
                .get("snapshotId").asText();

        mockMvc.perform(get("/api/v1/market-data/snapshots/" + snapshotId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.observationCount").value(2));

        // 4. Value mid-period bond using imported snapshot quote
        MvcResult midVal = mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-MID-3Y",
                                  "valuationDate": "2026-04-15",
                                  "snapshotId": "%s",
                                  "marketDataReference": "P13-OBS-06",
                                  "dayCountConvention": "THIRTY_360_US",
                                  "compoundingConvention": "SEMIANNUAL",
                                  "persistRecord": true
                                }
                                """.formatted(snapshotId)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode midNode = objectMapper.readTree(midVal.getResponse().getContentAsString());

        // Only 4 remaining flows (2026-07-15, 2027-01-15, 2027-07-15, 2028-01-15); 2025-07-15 and 2026-01-15 excluded
        assertThat(midNode.get("futureCashFlowCount").asInt()).isEqualTo(4);
        assertThat(midNode.get("trace").get("entries").get(0).get("paymentDate").asText()).isEqualTo("2026-07-15");

        BigDecimal clean = midNode.get("cleanPrice").decimalValue();
        BigDecimal accrued = midNode.get("accruedInterest").decimalValue();
        BigDecimal dirty = midNode.get("dirtyPrice").decimalValue();
        assertThat(accrued).isEqualByComparingTo("15.00"); // Half of $30 semiannual coupon
        assertThat(clean).isEqualByComparingTo(dirty.subtract(accrued));

        BigDecimal tracePvSum = BigDecimal.ZERO;
        for (JsonNode entry : midNode.get("trace").get("entries")) {
            tracePvSum = tracePvSum.add(entry.get("presentValue").decimalValue());
        }
        assertThat(tracePvSum.setScale(2, RoundingMode.HALF_EVEN)).isEqualByComparingTo(dirty);

        // 5. Value zero-coupon bond at 5% annual yield -> clean == dirty == 1000 / 1.05^2 = 907.03
        MvcResult zeroVal = mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-ZERO-2Y",
                                  "valuationDate": "2025-01-01",
                                  "snapshotId": "%s",
                                  "marketDataReference": "P13-OBS-ZERO",
                                  "dayCountConvention": "THIRTY_360_US",
                                  "compoundingConvention": "ANNUAL",
                                  "persistRecord": false
                                }
                                """.formatted(snapshotId)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode zeroNode = objectMapper.readTree(zeroVal.getResponse().getContentAsString());
        assertThat(zeroNode.get("accruedInterest").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(zeroNode.get("dirtyPrice").decimalValue()).isEqualByComparingTo("907.03");
        assertThat(zeroNode.get("cleanPrice").decimalValue()).isEqualByComparingTo("907.03");

        // 6. Maturity-date valuation -> 0 future flows, 0 prices
        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-ZERO-2Y",
                                  "valuationDate": "2027-01-01",
                                  "marketYield": 0.05,
                                  "dayCountConvention": "THIRTY_360_US",
                                  "compoundingConvention": "ANNUAL",
                                  "persistRecord": false
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.futureCashFlowCount").value(0))
                .andExpect(jsonPath("$.dirtyPrice").value(0.0))
                .andExpect(jsonPath("$.cleanPrice").value(0.0));

        // 7. Sensitivity consistency with pricing dirty price: DV01 == round(unroundedDirty * modDur * 0.0001)
        MvcResult sensRes = mockMvc.perform(post("/api/v1/analytics/sensitivity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valuationRequest": {
                                    "bondId": "P13-MID-3Y",
                                    "valuationDate": "2026-04-15",
                                    "snapshotId": "%s",
                                    "marketDataReference": "P13-OBS-06",
                                    "dayCountConvention": "THIRTY_360_US",
                                    "compoundingConvention": "SEMIANNUAL",
                                    "persistRecord": false
                                  }
                                }
                                """.formatted(snapshotId)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode sensNode = objectMapper.readTree(sensRes.getResponse().getContentAsString());
        BigDecimal unroundedDirty = sensNode.get("unroundedDirtyPrice").decimalValue();
        BigDecimal modDur = sensNode.get("modifiedDuration").decimalValue();
        BigDecimal expectedDv01 = unroundedDirty.multiply(modDur, REF_MC)
                .multiply(new BigDecimal("0.0001"), REF_MC)
                .setScale(2, RoundingMode.HALF_EVEN);
        assertThat(sensNode.get("dv01").decimalValue()).isEqualByComparingTo(expectedDv01);

        // 8. Elasticity consistency: valuation-driven demand matches Q0 * (P / P0)^E
        MvcResult elastRes = mockMvc.perform(post("/api/v1/analytics/elasticity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valuationRequest": {
                                    "bondId": "P13-ZERO-2Y",
                                    "valuationDate": "2025-01-01",
                                    "marketYield": 0.05,
                                    "dayCountConvention": "THIRTY_360_US",
                                    "compoundingConvention": "ANNUAL",
                                    "persistRecord": false
                                  },
                                  "referencePrice": 1000.00,
                                  "referenceDemandQuantity": 500.00,
                                  "elasticityCoefficient": -1.50
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode elastNode = objectMapper.readTree(elastRes.getResponse().getContentAsString());
        assertThat(ElasticityRegime.valueOf(elastNode.get("elasticityRegime").asText()))
                .isEqualTo(ElasticityRegime.ELASTIC);
        double expectedQty = 500.0 * Math.pow(elastNode.get("proposedPrice").asDouble() / 1000.0, -1.5);
        assertThat(elastNode.get("estimatedDemandQuantity").asDouble()).isCloseTo(expectedQty, within(1e-4));
    }

    @Test
    void repeatedHttpAndConcurrentPermutedBatchesAreDeterministicWithNoSharedStateContamination() throws Exception {
        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-DET-5Y",
                                  "name": "Phase13 Determinism 5Y",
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
                                """))
                .andExpect(status().isCreated());

        // 15 repeated identical HTTP valuations -> identical clean/dirty/accrued prices & trace
        String valJson = """
                {
                  "bondId": "P13-DET-5Y",
                  "valuationDate": "2025-07-01",
                  "marketYield": 0.0725,
                  "dayCountConvention": "ACT_ACT_ISDA",
                  "compoundingConvention": "ANNUAL",
                  "persistRecord": false
                }
                """;
        JsonNode baseline = null;
        for (int i = 0; i < 15; i++) {
            MvcResult r = mockMvc.perform(post("/api/v1/pricing/valuate")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(valJson))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode current = objectMapper.readTree(r.getResponse().getContentAsString());
            if (baseline == null) {
                baseline = current;
            } else {
                assertThat(current.get("cleanPrice")).isEqualTo(baseline.get("cleanPrice"));
                assertThat(current.get("dirtyPrice")).isEqualTo(baseline.get("dirtyPrice"));
                assertThat(current.get("accruedInterest")).isEqualTo(baseline.get("accruedInterest"));
                assertThat(current.get("trace")).isEqualTo(baseline.get("trace"));
            }
        }

        // Batch determinism: sequential vs parallel AND shuffled input order produce identical per-correlation results
        BondPricingEngine pricingEngine = new BondPricingEngine();
        List<BatchValuationItem> ordered = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            CouponFrequency freq = CouponFrequency.values()[i % CouponFrequency.values().length];
            DayCountConvention dcc = DayCountConvention.values()[i % DayCountConvention.values().length];
            CompoundingConvention comp = CompoundingConvention.values()[i % CompoundingConvention.values().length];
            LocalDate issue = LocalDate.of(2025, 1, 1);
            LocalDate maturity = issue.plusYears(2 + (i % 6));
            LocalDate valDate = issue.plusDays(30 + i * 2);
            Bond b = new Bond("DET-" + i, "Bond " + i, "Issuer", USD,
                    new BigDecimal(1000 + i * 100), issue, maturity);
            BondTerms t = new BondTerms(new CouponConfiguration(new BigDecimal("0.045"), freq, CouponPaymentRule.REGULAR),
                    dcc, comp, freq);
            ValuationRequest req = new ValuationRequest("DET-" + i, valDate,
                    new BigDecimal("0.055").add(new BigDecimal("0.001").multiply(BigDecimal.valueOf(i % 10))),
                    null, dcc, comp);
            ordered.add(new BatchValuationItem("CORR-" + i, b, t, req));
        }

        List<BatchValuationItem> reversed = new ArrayList<>(ordered);
        Collections.reverse(reversed);

        try (BatchBondPricingEngine batchEngine = new BatchBondPricingEngine(
                pricingEngine, new BatchProcessingConfig(500, 4, 500))) {
            var seq = batchEngine.executeSequential(new com.bondx.engine.batch.BatchValuationRequest(ordered));
            var par = batchEngine.executeParallel(new com.bondx.engine.batch.BatchValuationRequest(ordered));
            var revPar = batchEngine.executeParallel(new com.bondx.engine.batch.BatchValuationRequest(reversed));

            Map<String, BondValuationResult> seqByCorr = new HashMap<>();
            for (int i = 0; i < ordered.size(); i++) {
                BatchValuationItemResult s = seq.results().get(i);
                BatchValuationItemResult p = par.results().get(i);
                assertThat(p.correlationId()).isEqualTo(s.correlationId());
                assertThat(p.valuationResult()).isEqualTo(s.valuationResult());
                seqByCorr.put(s.correlationId(), s.valuationResult());
            }

            // Reversed order must reverse output positions while leaving each item's valuation identical
            for (int i = 0; i < reversed.size(); i++) {
                BatchValuationItemResult r = revPar.results().get(i);
                assertThat(r.correlationId()).isEqualTo(reversed.get(i).correlationId());
                assertThat(r.valuationResult()).isEqualTo(seqByCorr.get(r.correlationId()));
            }
        }
    }

    @Test
    void failureIsolationEdgeConditionsAndOversizedBatchConstraintsHold() throws Exception {
        // 1. Extreme valid notional ($100B) & negative yield within periodic boundary (-0.50)
        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-EXTREME",
                                  "name": "Phase13 $100B Sovereign",
                                  "issuer": "Sovereign",
                                  "currency": "USD",
                                  "faceValue": 100000000000.00,
                                  "issueDate": "2025-01-01",
                                  "maturityDate": "2027-01-01",
                                  "terms": {
                                    "couponRate": 0.04,
                                    "couponFrequency": "ANNUAL",
                                    "paymentRule": "REGULAR",
                                    "dayCountConvention": "THIRTY_360_US",
                                    "compoundingConvention": "ANNUAL",
                                    "paymentFrequency": "ANNUAL"
                                  }
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-EXTREME",
                                  "valuationDate": "2025-01-01",
                                  "marketYield": -0.50,
                                  "dayCountConvention": "THIRTY_360_US",
                                  "compoundingConvention": "ANNUAL",
                                  "persistRecord": false
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dirtyPrice").isNumber());

        // 2. Yield <= -1.00 under periodic compounding -> 400 Bad Request
        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-EXTREME",
                                  "valuationDate": "2025-01-01",
                                  "marketYield": -1.00,
                                  "dayCountConvention": "THIRTY_360_US",
                                  "compoundingConvention": "ANNUAL",
                                  "persistRecord": false
                                }
                                """))
                .andExpect(status().isBadRequest());

        // 3. Invalid valuation date (before issueDate), invalid bond terms, unsupported enum -> 400
        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-EXTREME",
                                  "valuationDate": "2024-12-31",
                                  "marketYield": 0.05,
                                  "dayCountConvention": "THIRTY_360_US",
                                  "compoundingConvention": "ANNUAL",
                                  "persistRecord": false
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-BAD-TERMS",
                                  "name": "Bad Terms",
                                  "issuer": "Issuer",
                                  "currency": "USD",
                                  "faceValue": 1000.00,
                                  "issueDate": "2028-01-01",
                                  "maturityDate": "2025-01-01",
                                  "terms": {
                                    "couponRate": -0.01,
                                    "couponFrequency": "ANNUAL",
                                    "paymentRule": "REGULAR",
                                    "dayCountConvention": "THIRTY_360_US",
                                    "compoundingConvention": "ANNUAL",
                                    "paymentFrequency": "ANNUAL"
                                  }
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-EXTREME",
                                  "valuationDate": "2025-01-01",
                                  "marketYield": 0.05,
                                  "dayCountConvention": "UNSUPPORTED_DCC",
                                  "compoundingConvention": "ANNUAL",
                                  "persistRecord": false
                                }
                                """))
                .andExpect(status().isBadRequest());

        // 4. Duplicate market-data observation IDs within same CSV -> 400 all-or-nothing
        mockMvc.perform(post("/api/v1/market-data/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceFile": "dup-obs.csv",
                                  "csvContent": "observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield\\nDUP-1,2025-01-01,UST-5Y,USD,2030-01-01,5Y,0.04\\nDUP-1,2025-01-01,UST-5Y,USD,2030-01-01,5Y,0.05"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Market data import validation failed"));

        // Missing snapshot -> 404
        mockMvc.perform(get("/api/v1/market-data/snapshots/DOES-NOT-EXIST"))
                .andExpect(status().isNotFound());

        // 5. Empty & oversized (>10,000 items) batch requests -> 400 Bad Request
        mockMvc.perform(post("/api/v1/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "executionMode": "PARALLEL",
                                  "persistResults": false,
                                  "items": []
                                }
                                """))
                .andExpect(status().isBadRequest());

        List<BatchValuationItemRequest> overLimit = new ArrayList<>(10_001);
        BondValuationRequest tinyReq = new BondValuationRequest(
                "P13-EXTREME", LocalDate.of(2025, 1, 1), new BigDecimal("0.04"),
                null, null, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL, false
        );
        for (int i = 0; i < 10_001; i++) {
            overLimit.add(new BatchValuationItemRequest("OVER-" + i, tinyReq));
        }
        mockMvc.perform(post("/api/v1/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BatchValuationRequest(BatchExecutionMode.PARALLEL, false, overLimit))))
                .andExpect(status().isBadRequest());

        // 6. Mixed-validity HTTP batch preserves order and isolates invalid items cleanly
        mockMvc.perform(post("/api/v1/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "executionMode": "PARALLEL",
                                  "persistResults": false,
                                  "items": [
                                    {
                                      "correlationId": "MIX-1",
                                      "valuationRequest": {
                                        "bondId": "P13-EXTREME",
                                        "valuationDate": "2025-01-01",
                                        "marketYield": 0.04,
                                        "dayCountConvention": "THIRTY_360_US",
                                        "compoundingConvention": "ANNUAL",
                                        "persistRecord": false
                                      }
                                    },
                                    {
                                      "correlationId": "MIX-2",
                                      "valuationRequest": {
                                        "bondId": "MISSING-BOND",
                                        "valuationDate": "2025-01-01",
                                        "marketYield": 0.04,
                                        "dayCountConvention": "THIRTY_360_US",
                                        "compoundingConvention": "ANNUAL",
                                        "persistRecord": false
                                      }
                                    },
                                    {
                                      "correlationId": "MIX-3",
                                      "valuationRequest": {
                                        "bondId": "P13-EXTREME",
                                        "valuationDate": "2025-01-01",
                                        "snapshotId": "NO-SUCH-SNAP",
                                        "marketDataReference": "NO-OBS",
                                        "dayCountConvention": "THIRTY_360_US",
                                        "compoundingConvention": "ANNUAL",
                                        "persistRecord": false
                                      }
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(3))
                .andExpect(jsonPath("$.successCount").value(1))
                .andExpect(jsonPath("$.failureCount").value(2))
                .andExpect(jsonPath("$.results[0].status").value("SUCCESS"))
                .andExpect(jsonPath("$.results[1].status").value("FAILURE"))
                .andExpect(jsonPath("$.results[1].failureType").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.results[2].status").value("FAILURE"))
                .andExpect(jsonPath("$.results[2].failureType").value("VALIDATION_ERROR"));
    }

    @Test
    void sampleWorkflowExecutesWellWithinThreeMinuteBudget() throws Exception {
        long startNanos = System.nanoTime();

        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-3MIN-5Y",
                                  "name": "Phase13 3-Min Workflow 5Y",
                                  "issuer": "BondX Treasury",
                                  "currency": "USD",
                                  "faceValue": 10000.00,
                                  "issueDate": "2025-01-01",
                                  "maturityDate": "2030-01-01",
                                  "terms": {
                                    "couponRate": 0.08,
                                    "couponFrequency": "SEMIANNUAL",
                                    "paymentRule": "REGULAR",
                                    "dayCountConvention": "THIRTY_360_US",
                                    "compoundingConvention": "SEMIANNUAL",
                                    "paymentFrequency": "SEMIANNUAL"
                                  }
                                }
                                """))
                .andExpect(status().isCreated());

        MvcResult snapRes = mockMvc.perform(post("/api/v1/market-data/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceFile": "3min-sample.csv",
                                  "csvContent": "observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield\\nS-1Y,2025-01-01,UST-1Y,USD,2026-01-01,1Y,0.0425\\nS-2Y,2025-01-01,UST-2Y,USD,2027-01-01,2Y,0.0440\\nS-5Y,2025-01-01,P13-3MIN-5Y,USD,2030-01-01,5Y,0.0600\\nS-10Y,2025-01-01,UST-10Y,USD,2035-01-01,10Y,0.0490"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String snapId = objectMapper.readTree(snapRes.getResponse().getContentAsString())
                .get("snapshotId").asText();

        mockMvc.perform(post("/api/v1/pricing/valuate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bondId": "P13-3MIN-5Y",
                                  "valuationDate": "2025-01-01",
                                  "snapshotId": "%s",
                                  "marketDataReference": "S-5Y",
                                  "dayCountConvention": "THIRTY_360_US",
                                  "compoundingConvention": "SEMIANNUAL",
                                  "persistRecord": true
                                }
                                """.formatted(snapId)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/analytics/sensitivity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valuationRequest": {
                                    "bondId": "P13-3MIN-5Y",
                                    "valuationDate": "2025-01-01",
                                    "snapshotId": "%s",
                                    "marketDataReference": "S-5Y",
                                    "dayCountConvention": "THIRTY_360_US",
                                    "compoundingConvention": "SEMIANNUAL",
                                    "persistRecord": false
                                  }
                                }
                                """.formatted(snapId)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/analytics/elasticity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "valuationRequest": {
                                    "bondId": "P13-3MIN-5Y",
                                    "valuationDate": "2025-01-01",
                                    "marketYield": 0.06,
                                    "dayCountConvention": "THIRTY_360_US",
                                    "compoundingConvention": "SEMIANNUAL",
                                    "persistRecord": false
                                  },
                                  "referencePrice": 10000.00,
                                  "referenceDemandQuantity": 1000.00,
                                  "elasticityCoefficient": -1.50
                                }
                                """))
                .andExpect(status().isOk());

        // Include a 250-item HTTP batch valuation in the workflow
        List<BatchValuationItemRequest> batchItems = new ArrayList<>(250);
        for (int i = 0; i < 250; i++) {
            batchItems.add(new BatchValuationItemRequest(
                    "WF-" + i,
                    new BondValuationRequest(
                            "P13-3MIN-5Y",
                            LocalDate.of(2025, 1, 1).plusDays(i % 60),
                            new BigDecimal("0.06"),
                            null,
                            null,
                            DayCountConvention.THIRTY_360_US,
                            CompoundingConvention.SEMIANNUAL,
                            false
                    )
            ));
        }
        mockMvc.perform(post("/api/v1/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BatchValuationRequest(BatchExecutionMode.PARALLEL, true, batchItems))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(250));

        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        System.out.println("PHASE13_3MIN_SAMPLE_WORKFLOW_MS=" + elapsedMs);
        assertThat(elapsedMs).isLessThan(180_000L);
    }

    @Test
    void closeDuringActiveBatchNeverHangsAndCompletesCleanly() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        BondPricingEngine slow = new BondPricingEngine() {
            @Override
            public BondValuationResult price(Bond bond, BondTerms terms, ValuationRequest request) {
                entered.countDown();
                try {
                    release.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return super.price(bond, terms, request);
            }
        };

        Bond b = new Bond("SD-1", "Shutdown Bond", "Issuer", USD,
                new BigDecimal("1000.00"), LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        BondTerms t = new BondTerms(new CouponConfiguration(new BigDecimal("0.05"),
                CouponFrequency.ANNUAL, CouponPaymentRule.REGULAR),
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL, CouponFrequency.ANNUAL);
        ValuationRequest r = new ValuationRequest("SD-1", LocalDate.of(2025, 1, 1),
                new BigDecimal("0.05"), null, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);

        BatchBondPricingEngine engine = new BatchBondPricingEngine(slow, new BatchProcessingConfig(20, 2, 10));
        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            Future<com.bondx.engine.batch.BatchValuationResponse> batchFuture = caller.submit(
                    (Callable<com.bondx.engine.batch.BatchValuationResponse>) () ->
                            engine.executeParallel(new com.bondx.engine.batch.BatchValuationRequest(
                                    List.of(
                                            new BatchValuationItem("S1", b, t, r),
                                            new BatchValuationItem("S2", b, t, r)
                                    ))));
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            release.countDown();
            engine.close();
            var response = batchFuture.get(5, TimeUnit.SECONDS);
            assertThat(response.totalCount()).isEqualTo(2);
            assertThat(engine.isShutdown()).isTrue();
            assertThatThrownBy(() -> engine.executeParallel(
                    new com.bondx.engine.batch.BatchValuationRequest(List.of(new BatchValuationItem("S3", b, t, r)))))
                    .isInstanceOf(DomainValidationException.class);
        } finally {
            engine.close();
            caller.shutdownNow();
        }
    }
}
