package com.banking.platform.payment.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.banking.platform.payment.PaymentServiceApplication;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(classes = PaymentServiceApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("local")
class PaymentControllerAuthorizationIntegrationTests {
    private static final String ISSUER = "https://issuer.test/realms/banking";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("payment_auth_test")
            .withUsername("payment")
            .withPassword("payment");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("payment.security.issuer-uri", () -> ISSUER);
        registry.add("payment.security.jwk-set-uri", () -> ISSUER + "/certs");
        registry.add("payment.security.audience", () -> "payment-service");
        registry.add("payment.outbox.enabled", () -> "false");
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @BeforeEach
    void clear() {
        jdbc.update("DELETE FROM payment_schema.payment_idempotency");
        jdbc.update("DELETE FROM payment_schema.payment_outcomes");
        jdbc.update("DELETE FROM payment_schema.payment_audit");
        jdbc.update("DELETE FROM payment_schema.payment_submission_outbox");
        jdbc.update("DELETE FROM payment_schema.payments");
    }

    @Test
    void unauthenticatedSubmitIsRejectedWithRfc9457Problem() throws Exception {
        mockMvc.perform(post("/internal/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"transferId":"%s","destinationReference":"TIMEOUT",
                                 "amount":"100.00","currency":"VND","correlationId":"corr"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().exists(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void submitGetAndReconcileUnresolvedPaymentEndToEnd() throws Exception {
        stubJwt("operator-token", "payment:submit", "payment:reconcile");
        UUID transferId = UUID.randomUUID();
        String body = """
                {"transferId":"%s","destinationReference":"TIMEOUT",
                 "amount":"100.00","currency":"VND","correlationId":"corr"}
                """.formatted(transferId);

        String response = mockMvc.perform(post("/internal/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header("Idempotency-Key", "idem-" + transferId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer operator-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_SUBMISSION"))
                .andReturn().getResponse().getContentAsString();
        String paymentId = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(response).get("paymentId").asText();

        mockMvc.perform(get("/internal/payments/" + paymentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer operator-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(paymentId));

        mockMvc.perform(post("/internal/payments/" + paymentId + "/reconcile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer operator-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNRESOLVED"));

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM payment_schema.payment_outcomes
                WHERE outcome = 'UNRESOLVED'
                """, Integer.class)).isEqualTo(1);
    }

    @Test
    void missingClientRolesAreRejectedWithRfc9457Forbidden() throws Exception {
        stubJwt("no-role-token");
        UUID transferId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();

        mockMvc.perform(post("/internal/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"transferId":"%s","destinationReference":"dest-1",
                                 "amount":"100.00","currency":"VND","correlationId":"corr"}
                                """.formatted(transferId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer no-role-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(get("/internal/payments/" + paymentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer no-role-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/internal/payments/" + paymentId + "/reconcile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer no-role-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/internal/payments/" + paymentId + "/outcomes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"outcome":"SETTLED","outcomeSource":"PROVIDER_CALLBACK",
                                 "providerReference":"ref-1","correlationId":"corr"}
                                """)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer no-role-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void submitterCannotRecordOutcomeOrReconcileAndOutcomeRoleIsEnforced() throws Exception {
        stubJwt("submitter-token", "payment:submit");
        stubJwt("outcome-token", "payment:outcome:record");
        UUID transferId = UUID.randomUUID();

        String response = mockMvc.perform(post("/internal/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"transferId":"%s","destinationReference":"dest-1",
                                 "amount":"100.00","currency":"VND","correlationId":"corr"}
                                """.formatted(transferId))
                        .header("Idempotency-Key", "idem-" + transferId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer submitter-token"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String paymentId = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(response).get("paymentId").asText();

        mockMvc.perform(post("/internal/payments/" + paymentId + "/reconcile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer submitter-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/internal/payments/" + paymentId + "/outcomes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"outcome":"SETTLED","outcomeSource":"PROVIDER_CALLBACK",
                                 "providerReference":"ref-1","correlationId":"corr"}
                                """)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer submitter-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/internal/payments/" + paymentId + "/outcomes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"outcome":"SETTLED","outcomeSource":"PROVIDER_CALLBACK",
                                 "providerReference":"ref-1","correlationId":"corr"}
                                """)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer outcome-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SETTLED"));
    }

    private void stubJwt(String tokenValue, String... roles) {
        Instant now = Instant.now();
        Jwt.Builder builder = Jwt.withTokenValue(tokenValue)
                .header("alg", "none")
                .issuer(ISSUER)
                .audience(List.of("payment-service"))
                .subject("payment-operator")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300));
        if (roles.length > 0) {
            builder.claim("resource_access", Map.of(
                    "payment-service", Map.of("roles", List.of(roles))));
        }
        when(jwtDecoder.decode(tokenValue)).thenReturn(builder.build());
    }
}
