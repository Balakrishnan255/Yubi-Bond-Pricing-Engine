package com.bondx.exception;

import com.bondx.engine.marketdata.MarketDataImportException;
import com.bondx.engine.marketdata.MarketDataRowError;
import com.bondx.validation.DomainValidationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestEndpointController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void handlesControlledBondXException() throws Exception {
        mockMvc.perform(get("/test/bondx-error"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("Unprocessable Entity"))
                .andExpect(jsonPath("$.message").value("Invalid convention"))
                .andExpect(jsonPath("$.path").value("/test/bondx-error"));
    }

    @Test
    void handlesBeanValidationFailure() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.fieldErrors.name").value("must not be blank"));
    }

    @Test
    void handlesMalformedJsonPayload() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Malformed request payload"));
    }

    @Test
    void handlesUnexpectedExceptionWithoutLeakingDetails() throws Exception {
        mockMvc.perform(get("/test/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("An unexpected internal error occurred"));
    }

    @Test
    void handlesDomainValidationMarketImportAndDataIntegrityExceptionsSafely() throws Exception {
        mockMvc.perform(get("/test/domain-error"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("valuationDate must not be before issueDate"));

        mockMvc.perform(get("/test/import-error"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Market data import validation failed"))
                .andExpect(jsonPath("$.fieldErrors['row[2].yield']").value("yield must be numeric"));

        mockMvc.perform(get("/test/db-conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Resource conflict or duplicate identifier"));

        mockMvc.perform(get("/test/typed-param").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid request parameter"))
                .andExpect(jsonPath("$.fieldErrors.page").exists());

        mockMvc.perform(get("/test/typed-param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.page").exists());

        mockMvc.perform(post("/test/typed-param").param("page", "1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }

    private record SamplePayload(@NotBlank(message = "must not be blank") String name) {
    }

    @RestController
    private static class TestEndpointController {

        @GetMapping("/test/bondx-error")
        void throwBondXException() {
            throw new BondXException(HttpStatus.UNPROCESSABLE_ENTITY, "Invalid convention");
        }

        @PostMapping("/test/validate")
        String validate(@Valid @RequestBody SamplePayload payload) {
            return payload.name();
        }

        @GetMapping("/test/unexpected")
        void throwUnexpected() {
            throw new IllegalStateException("sensitive internal detail");
        }

        @GetMapping("/test/domain-error")
        void throwDomainValidation() {
            throw new DomainValidationException("valuationDate must not be before issueDate");
        }

        @GetMapping("/test/import-error")
        void throwMarketImport() {
            throw new MarketDataImportException(
                    "Invalid CSV",
                    List.of(new MarketDataRowError(2, "yield", "yield must be numeric"))
            );
        }

        @GetMapping("/test/db-conflict")
        void throwDataIntegrity() {
            throw new DataIntegrityViolationException("duplicate key violates unique constraint uq_secret_sql");
        }

        @GetMapping("/test/typed-param")
        String typedParam(@RequestParam int page) {
            return String.valueOf(page);
        }
    }
}
