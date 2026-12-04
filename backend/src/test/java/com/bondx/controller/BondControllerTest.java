package com.bondx.controller;

import com.bondx.api.dto.bond.BondResponse;
import com.bondx.api.dto.bond.BondSummaryResponse;
import com.bondx.api.dto.bond.BondTermsResponse;
import com.bondx.api.dto.bond.CreateBondRequest;
import com.bondx.api.dto.bond.UpdateBondRequest;
import com.bondx.api.dto.common.PagedResponse;
import com.bondx.application.bond.BondApplicationService;
import com.bondx.exception.BondXException;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BondController.class)
class BondControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BondApplicationService bondService;

    @Test
    void createBondReturns201CreatedWithLocationHeaderAndExactDecimalsAndDates() throws Exception {
        BondResponse response = sampleBondResponse("BOND-101");
        when(bondService.createBond(any(CreateBondRequest.class))).thenReturn(response);

        String payload = """
                {
                  "bondId": "BOND-101",
                  "name": "US Treasury 5Y",
                  "issuer": "US Treasury",
                  "currency": "USD",
                  "faceValue": 10000.00,
                  "issueDate": "2025-01-01",
                  "maturityDate": "2030-01-01",
                  "terms": {
                    "couponRate": 0.0525,
                    "couponFrequency": "SEMIANNUAL",
                    "paymentRule": "REGULAR",
                    "dayCountConvention": "ACT_ACT_ISDA",
                    "compoundingConvention": "SEMIANNUAL",
                    "paymentFrequency": "SEMIANNUAL"
                  }
                }
                """;

        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/bonds/BOND-101"))
                .andExpect(jsonPath("$.bondId").value("BOND-101"))
                .andExpect(jsonPath("$.issueDate").value("2025-01-01"))
                .andExpect(jsonPath("$.maturityDate").value("2030-01-01"))
                .andExpect(jsonPath("$.createdAt").value("2025-01-01T10:15:30Z"))
                .andExpect(content().string(containsString("\"faceValue\":10000.00")))
                .andExpect(content().string(containsString("\"couponRate\":0.0525")));
    }

    @Test
    void getBondReturns200OkAndMissingBondReturns404NotFound() throws Exception {
        when(bondService.getBond("BOND-101")).thenReturn(sampleBondResponse("BOND-101"));
        when(bondService.getBond("MISSING"))
                .thenThrow(new BondXException(HttpStatus.NOT_FOUND, "Bond not found: MISSING"));

        mockMvc.perform(get("/api/v1/bonds/BOND-101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bondId").value("BOND-101"))
                .andExpect(jsonPath("$.currency").value("USD"));

        mockMvc.perform(get("/api/v1/bonds/MISSING"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Bond not found: MISSING"));
    }

    @Test
    void createDuplicateBondReturns409Conflict() throws Exception {
        when(bondService.createBond(any(CreateBondRequest.class)))
                .thenThrow(new BondXException(HttpStatus.CONFLICT, "Bond with bondId 'BOND-101' already exists"));

        String payload = """
                {
                  "bondId": "BOND-101",
                  "name": "Duplicate",
                  "issuer": "Issuer",
                  "currency": "USD",
                  "faceValue": 1000.00,
                  "issueDate": "2025-01-01",
                  "maturityDate": "2030-01-01",
                  "terms": {
                    "couponRate": 0.05,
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
                        .content(payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Bond with bondId 'BOND-101' already exists"));
    }

    @Test
    void createInvalidBondReturns400WithFieldErrors() throws Exception {
        String invalidPayload = """
                {
                  "bondId": "",
                  "name": "Bad Bond",
                  "issuer": "Issuer",
                  "currency": "usd",
                  "faceValue": 0,
                  "issueDate": "2025-01-01",
                  "maturityDate": "2030-01-01",
                  "terms": null
                }
                """;

        mockMvc.perform(post("/api/v1/bonds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.fieldErrors.bondId").exists())
                .andExpect(jsonPath("$.fieldErrors.currency").exists())
                .andExpect(jsonPath("$.fieldErrors.faceValue").exists())
                .andExpect(jsonPath("$.fieldErrors.terms").exists());

        verifyNoInteractions(bondService);
    }

    @Test
    void listBondsSupportsPaginationAndFiltersAndRejectsInvalidPaginationParameters() throws Exception {
        PagedResponse<BondSummaryResponse> paged = new PagedResponse<>(
                List.of(new BondSummaryResponse(
                        "BOND-101",
                        "US Treasury 5Y",
                        "US Treasury",
                        "USD",
                        new BigDecimal("10000.00"),
                        LocalDate.of(2025, 1, 1),
                        LocalDate.of(2030, 1, 1),
                        new BigDecimal("0.0525"),
                        CouponFrequency.SEMIANNUAL
                )),
                0,
                10,
                1,
                1,
                true
        );
        when(bondService.listBonds(eq("USD"), eq("Treasury"), any())).thenReturn(paged);

        mockMvc.perform(get("/api/v1/bonds")
                        .param("currency", "USD")
                        .param("issuer", "Treasury")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].bondId").value("BOND-101"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(1));

        verify(bondService).listBonds("USD", "Treasury", PageRequest.of(0, 10, Sort.by("bondId").ascending()));

        mockMvc.perform(get("/api/v1/bonds").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/v1/bonds").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/v1/bonds").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/v1/bonds").param("page", "notANumber"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.page").exists());

        mockMvc.perform(get("/api/v1/bonds").param("currency", "us"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.currency").exists());
    }

    @Test
    void updateBondReturns200Ok() throws Exception {
        BondResponse updated = sampleBondResponse("BOND-101");
        when(bondService.updateBond(eq("BOND-101"), any(UpdateBondRequest.class))).thenReturn(updated);

        String payload = """
                {
                  "name": "US Treasury 5Y Updated",
                  "issuer": "US Treasury",
                  "currency": "USD",
                  "faceValue": 10000.00,
                  "issueDate": "2025-01-01",
                  "maturityDate": "2030-01-01",
                  "terms": {
                    "couponRate": 0.0525,
                    "couponFrequency": "SEMIANNUAL",
                    "paymentRule": "REGULAR",
                    "dayCountConvention": "ACT_ACT_ISDA",
                    "compoundingConvention": "SEMIANNUAL",
                    "paymentFrequency": "SEMIANNUAL"
                  }
                }
                """;

        mockMvc.perform(put("/api/v1/bonds/BOND-101")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bondId").value("BOND-101"));
    }

    private static BondResponse sampleBondResponse(String bondId) {
        return new BondResponse(
                bondId,
                "US Treasury 5Y",
                "US Treasury",
                "USD",
                new BigDecimal("10000.00"),
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2030, 1, 1),
                new BondTermsResponse(
                        new BigDecimal("0.0525"),
                        CouponFrequency.SEMIANNUAL,
                        CouponPaymentRule.REGULAR,
                        DayCountConvention.ACT_ACT_ISDA,
                        CompoundingConvention.SEMIANNUAL,
                        CouponFrequency.SEMIANNUAL
                ),
                Instant.parse("2025-01-01T10:15:30Z")
        );
    }
}
