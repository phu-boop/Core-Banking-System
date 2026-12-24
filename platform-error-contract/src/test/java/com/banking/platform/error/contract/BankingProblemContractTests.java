package com.banking.platform.error.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class BankingProblemContractTests {
    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void problemContainsRfc9457MembersAndLocalExtensions() {
        MDC.put("correlationId", "corr-123");
        MDC.put("traceId", "trace-456");

        var problem = BankingProblems.of(HttpStatus.UNPROCESSABLE_ENTITY,
                "LEDGER.INSUFFICIENT_FUNDS", "Insufficient funds",
                "The source account does not have sufficient available balance.",
                "/v1/transfers/internal/abc");

        assertThat(problem.getType().toString())
                .isEqualTo("https://problems.core-banking.internal/v1/ledger/insufficient-funds");
        assertThat(problem.getStatus()).isEqualTo(422);
        assertThat(problem.getTitle()).isEqualTo("Insufficient funds");
        assertThat(problem.getDetail()).doesNotContain("Exception", "SQL", "at ");
        assertThat(problem.getProperties())
                .containsEntry("code", "LEDGER.INSUFFICIENT_FUNDS")
                .containsEntry("correlationId", "corr-123")
                .containsEntry("traceId", "trace-456")
                .containsEntry("retryable", false);
    }

    @RestController
    static class ProbeController {
        @GetMapping("/bad")
        void bad() {
            throw new IllegalArgumentException("internal secret detail");
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("stack or SQL details");
        }

        @GetMapping("/missing")
        void missing() {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Resource not found");
        }
    }

    @Test
    void fallbackAdviceReturnsProblemJsonAndNeverEchoesRawMessages() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new BankingProblemAdvice())
                .build();

        mvc.perform(get("/bad"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.type").value(
                        "https://problems.core-banking.internal/v1/common/validation-failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("COMMON.VALIDATION_FAILED"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(jsonPath("$.detail").value("The request could not be processed."));

        mvc.perform(get("/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("COMMON.INTERNAL_ERROR"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(jsonPath("$.detail").value("The request could not be completed."));

        mvc.perform(get("/missing"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("COMMON.NOT_FOUND"))
                .andExpect(jsonPath("$.type").value(
                        "https://problems.core-banking.internal/v1/common/not-found"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void correlationFilterGeneratesIdAndRejectsInvalidHeader() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new BankingProblemAdvice())
                .addFilters(new CorrelationIdFilter("probe-service"))
                .build();

        mvc.perform(get("/bad").header("X-Correlation-Id", "corr-header"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Correlation-Id", "corr-header"))
                .andExpect(jsonPath("$.correlationId").value("corr-header"));

        mvc.perform(get("/bad").header("X-Correlation-Id", "bad header!"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("COMMON.INVALID_CORRELATION_ID"));
    }
}
