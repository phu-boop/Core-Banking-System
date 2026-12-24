package com.banking.platform.error.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Verifies the 401/403 contract shared by all secured services. */
class SecurityProblemContractTests {
    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void authenticationEntryPointReturnsProblemJsonWithWwwAuthenticateAndCorrelation() throws Exception {
        MDC.put(CorrelationContext.MDC_KEY, "corr-401");
        MDC.put("traceId", "trace-401");
        HttpServletRequest request = new MockHttpServletRequest("GET", "/v1/accounts/123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new ProblemAuthenticationEntryPoint().commence(request, response,
                new BadCredentialsException("bad secret from IdP"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).startsWith("application/problem+json");
        assertThat(response.getHeader("WWW-Authenticate"))
                .isEqualTo("Bearer realm=\"core-banking\", error=\"invalid_token\"");
        String body = response.getContentAsString();
        assertThat(body)
                .contains("\"code\":\"AUTH.INVALID_TOKEN\"")
                .contains("\"correlationId\":\"corr-401\"")
                .contains("\"traceId\":\"trace-401\"")
                .contains("\"retryable\":false")
                .doesNotContain("bad secret from IdP");
    }

    @Test
    void accessDeniedHandlerReturnsProblemJsonWithForbiddenCode() throws Exception {
        MDC.put(CorrelationContext.MDC_KEY, "corr-403");
        HttpServletRequest request = new MockHttpServletRequest("GET", "/v1/customers/123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new ProblemAccessDeniedHandler().handle(request, response,
                new AccessDeniedException("internal grant detail"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).startsWith("application/problem+json");
        assertThat(response.getContentAsString())
                .contains("\"code\":\"AUTH.ACCESS_DENIED\"")
                .contains("\"correlationId\":\"corr-403\"")
                .doesNotContain("internal grant detail");
    }

    @RestController
    static class SecuredProbeController {
        @GetMapping("/denied")
        void denied() {
            throw new AccessDeniedException("internal grant detail");
        }

        @GetMapping("/unauthenticated")
        void unauthenticated() {
            throw new BadCredentialsException("raw IdP credential message");
        }
    }

    @Test
    void securityAdviceMapsMethodSecurityExceptionsToProblemJson() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new SecuredProbeController())
                .setControllerAdvice(new BankingProblemAdvice(), new BankingSecurityProblemAdvice())
                .addFilters(new CorrelationIdFilter("probe-service"))
                .build();

        mvc.perform(get("/denied").header("X-Correlation-Id", "corr-advice-403"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("AUTH.ACCESS_DENIED"))
                .andExpect(jsonPath("$.correlationId").value("corr-advice-403"))
                .andExpect(jsonPath("$.detail").value("Access to this operation is denied."));

        mvc.perform(get("/unauthenticated").header("X-Correlation-Id", "corr-advice-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(header().string("WWW-Authenticate",
                        "Bearer realm=\"core-banking\", error=\"invalid_token\""))
                .andExpect(jsonPath("$.code").value("AUTH.INVALID_TOKEN"))
                .andExpect(jsonPath("$.correlationId").value("corr-advice-401"));
    }
}
