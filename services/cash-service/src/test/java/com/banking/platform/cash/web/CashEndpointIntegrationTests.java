package com.banking.platform.cash.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.banking.platform.cash.CashServiceApplication;
import com.banking.platform.cash.integration.AccountEligibilityClient;
import com.banking.platform.cash.integration.AccountEligibilityClient.StaffAccountEligibility;
import com.banking.platform.cash.integration.IdentityPrincipalClient;
import com.banking.platform.cash.integration.IdentityPrincipalClient.IdentityGrant;
import com.banking.platform.cash.integration.IdentityPrincipalClient.IdentityPrincipal;
import com.banking.platform.cash.integration.LedgerPostingClient;
import com.banking.platform.cash.integration.LedgerPostingClient.LedgerOutcomeUnknownException;
import com.banking.platform.cash.integration.LedgerPostingClient.PostedJournal;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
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
@SpringBootTest(classes = CashServiceApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("local")
class CashEndpointIntegrationTests {
    private static final String ISSUER = "https://issuer.test/realms/banking";
    private static final UUID BRANCH_ID = UUID.randomUUID();
    private static final UUID DRAWER_ID = UUID.randomUUID();
    private static final UUID GL_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final UUID TELLER_ID = UUID.randomUUID();
    private static final UUID MANAGER_ID = UUID.randomUUID();

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("cash_test")
            .withUsername("cash")
            .withPassword("cash");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("cash.security.issuer-uri", () -> ISSUER);
        registry.add("cash.security.jwk-set-uri", () -> ISSUER + "/certs");
        registry.add("cash.security.audience", () -> "cash-service");
        registry.add("spring.security.oauth2.client.provider.keycloak.token-uri", () -> ISSUER + "/token");
        registry.add("spring.security.oauth2.client.registration.ledger-service.client-secret", () -> "test-secret");
        registry.add("spring.security.oauth2.client.registration.account-service.client-secret", () -> "test-secret");
    }

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;

    @MockitoBean JwtDecoder jwtDecoder;
    @MockitoBean IdentityPrincipalClient identityClient;
    @MockitoBean AccountEligibilityClient accountClient;
    @MockitoBean LedgerPostingClient ledgerClient;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM cash_schema.cash_audit");
        jdbc.update("DELETE FROM cash_schema.cash_receipts");
        jdbc.update("DELETE FROM cash_schema.cash_idempotency");
        jdbc.update("DELETE FROM cash_schema.cash_transactions");
        jdbc.update("DELETE FROM cash_schema.cash_drawers");
        jdbc.update(
                "INSERT INTO cash_schema.cash_drawers (drawer_id, branch_id, gl_account_id, currency, status) "
                        + "VALUES (?, ?, ?, 'VND', 'OPEN')",
                DRAWER_ID, BRANCH_ID, GL_ACCOUNT_ID);
        stubUser("teller-token", TELLER_ID, "teller",
                "cash:deposit", "cash:withdrawal", "cash:read", "receipt:read", "receipt:reprint");
        stubUser("manager-token", MANAGER_ID, "manager",
                "cash:approve", "cash:read", "receipt:read", "receipt:reprint");
        when(accountClient.getEligibility(eq(ACCOUNT_ID), any())).thenReturn(
                new StaffAccountEligibility(ACCOUNT_ID, "****9876", "VND", "ACTIVE", true));
    }

    @Test
    void depositIsIdempotentGeneratesReceiptAndReprintAudits() throws Exception {
        UUID journalId = UUID.randomUUID();
        when(ledgerClient.postJournal(any(), any(), any())).thenReturn(
                new PostedJournal(journalId, UUID.randomUUID(), "POSTED", OffsetDateTime.now()));
        String body = """
                {"branchId":"%s","accountId":"%s","amount":1500000,"currency":"VND","referenceNote":"Deposit 1"}
                """.formatted(BRANCH_ID, ACCOUNT_ID);

        String first = mockMvc.perform(post("/v1/cash/deposits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer teller-token")
                        .header("Idempotency-Key", "idem-dep-1")
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.maskedAccountNumber").value("****9876"))
                .andExpect(jsonPath("$.receiptId").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String txId = objectMapper.readTree(first).get("transactionId").asText();
        String receiptId = objectMapper.readTree(first).get("receiptId").asText();

        String replay = mockMvc.perform(post("/v1/cash/deposits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer teller-token")
                        .header("Idempotency-Key", "idem-dep-1")
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(replay).get("transactionId").asText()).isEqualTo(txId);

        mockMvc.perform(post("/v1/cash/receipts/" + receiptId + "/reprint")
                        .param("branchId", BRANCH_ID.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer teller-token")
                        .content("{\"reason\":\"Customer lost copy\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reprintCount").value(1))
                .andExpect(jsonPath("$.copy").value(true));
    }

    @Test
    void highValueWithdrawalEnforcesMakerCheckerAndReconcilesTimeout() throws Exception {
        when(ledgerClient.postJournal(any(), any(), any()))
                .thenThrow(new LedgerOutcomeUnknownException("timeout", null));
        String body = """
                {"branchId":"%s","accountId":"%s","amount":60000000,"currency":"VND","referenceNote":"Large withdrawal"}
                """.formatted(BRANCH_ID, ACCOUNT_ID);

        String created = mockMvc.perform(post("/v1/cash/withdrawals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer teller-token")
                        .header("Idempotency-Key", "idem-wd-1")
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn().getResponse().getContentAsString();
        String txId = objectMapper.readTree(created).get("transactionId").asText();

        mockMvc.perform(post("/v1/cash/transactions/" + txId + "/decisions")
                        .param("branchId", BRANCH_ID.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer manager-token")
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNKNOWN"))
                .andExpect(jsonPath("$.receiptId").doesNotExist());

        UUID reconciledJournalId = UUID.randomUUID();
        when(ledgerClient.findByOperationKey(any(), any())).thenReturn(
                new PostedJournal(reconciledJournalId, UUID.fromString(txId), "POSTED", OffsetDateTime.now()));
        mockMvc.perform(post("/v1/cash/transactions/" + txId + "/reconcile")
                        .param("branchId", BRANCH_ID.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer manager-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.ledgerJournalId").value(reconciledJournalId.toString()))
                .andExpect(jsonPath("$.receiptId").isNotEmpty());
    }

    @Test
    void unauthenticatedCashRequestReturnsProblemJson() throws Exception {
        mockMvc.perform(get("/v1/cash/transactions").param("branchId", BRANCH_ID.toString()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    private void stubUser(String token, UUID userId, String subject, String... permissions) {
        Instant now = Instant.now();
        when(jwtDecoder.decode(token)).thenReturn(Jwt.withTokenValue(token)
                .header("alg", "none").issuer(ISSUER).audience(List.of("cash-service"))
                .subject(subject).issuedAt(now).expiresAt(now.plusSeconds(300)).build());
        List<IdentityGrant> grants = java.util.Arrays.stream(permissions)
                .map(perm -> new IdentityGrant(perm, "BRANCH", BRANCH_ID.toString()))
                .toList();
        when(identityClient.currentPrincipal(token)).thenReturn(
                new IdentityPrincipal(userId, null, "ACTIVE", grants));
    }
}
