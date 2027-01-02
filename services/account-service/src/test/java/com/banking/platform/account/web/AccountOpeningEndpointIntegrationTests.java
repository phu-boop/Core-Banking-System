package com.banking.platform.account.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.banking.platform.account.AccountServiceApplication;
import com.banking.platform.account.integration.BranchReference;
import com.banking.platform.account.integration.BranchReferenceClient;
import com.banking.platform.account.integration.IdentityGrant;
import com.banking.platform.account.integration.IdentityPrincipal;
import com.banking.platform.account.integration.IdentityPrincipalClient;
import com.banking.platform.account.integration.LedgerBalanceClient;
import com.banking.platform.account.integration.PartyReference;
import com.banking.platform.account.integration.PartyReferenceClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(
        classes = AccountServiceApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountOpeningEndpointIntegrationTests {
    private static final String ISSUER = "https://issuer.example";
    private static final UUID BRANCH_A = UUID.fromString("b1000000-0000-4000-8000-000000000001");
    private static final UUID BRANCH_B = UUID.fromString("b2000000-0000-4000-8000-000000000002");
    private static final UUID TELLER_ID = UUID.fromString("11000000-0000-4000-8000-000000000001");
    private static final UUID APPROVER_ID = UUID.fromString("22000000-0000-4000-8000-000000000002");
    private static final UUID APPROVER_2_ID = UUID.fromString("33000000-0000-4000-8000-000000000003");
    private static final UUID PARTY_ID = UUID.fromString("c1000000-0000-4000-8000-000000000001");

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("account_opening_test")
            .withInitScript("init-account-roles.sql");

    @MockitoBean JwtDecoder jwtDecoder;
    @MockitoBean IdentityPrincipalClient identityPrincipalClient;
    @MockitoBean PartyReferenceClient partyReferenceClient;
    @MockitoBean BranchReferenceClient branchReferenceClient;
    @MockitoBean LedgerBalanceClient ledgerBalanceClient;

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("account.security.issuer-uri", () -> ISSUER);
        registry.add("account.security.jwk-set-uri", () -> ISSUER + "/jwks");
        registry.add("account.security.audience", () -> "account-service");
        registry.add("account.identity.base-url", () -> "http://localhost:8080");
        registry.add("account.identity.allow-http", () -> true);
        registry.add("account.party.base-url", () -> "http://localhost:8081");
        registry.add("account.party.allow-http", () -> true);
        registry.add("account.ledger.base-url", () -> "http://localhost:8086");
        registry.add("account.ledger.allow-http", () -> true);
        registry.add("spring.security.oauth2.client.registration.party-service.client-secret", () -> "test-secret");
        registry.add("spring.security.oauth2.client.provider.keycloak.token-uri",
                () -> ISSUER + "/protocol/openid-connect/token");
    }

    @BeforeEach
    void setup() {
        jdbc.execute("""
                TRUNCATE TABLE
                    account_schema.account_opening_audit,
                    account_schema.account_opening_idempotency_record,
                    account_schema.account_opening_request,
                    account_schema.account_audit,
                    account_schema.account_idempotency_record,
                    account_schema.account_status_history,
                    account_schema.account
                CASCADE
                """);

        mockToken("teller-tok", "teller-sub", TELLER_ID,
                new IdentityGrant("account-opening:request", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-opening:read", "BRANCH", BRANCH_A.toString()));
        mockToken("approver-tok", "approver-sub", APPROVER_ID,
                new IdentityGrant("account-opening:request", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-opening:approve", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-opening:read", "BRANCH", BRANCH_A.toString()));
        mockToken("approver2-tok", "approver2-sub", APPROVER_2_ID,
                new IdentityGrant("account-opening:approve", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-opening:read", "BRANCH", BRANCH_A.toString()));
        mockToken("self-approver-tok", "self-approver-sub", TELLER_ID,
                new IdentityGrant("account-opening:request", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-opening:approve", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-opening:read", "BRANCH", BRANCH_A.toString()));
        mockToken("branch-b-tok", "branch-b-sub", APPROVER_2_ID,
                new IdentityGrant("account-opening:approve", "BRANCH", BRANCH_B.toString()),
                new IdentityGrant("account-opening:read", "BRANCH", BRANCH_B.toString()));

        when(partyReferenceClient.findById(any(UUID.class), anyString()))
                .thenReturn(Optional.of(new PartyReference(PARTY_ID, "INDIVIDUAL", "ACTIVE")));
        when(branchReferenceClient.findById(BRANCH_A, "corr-1"))
                .thenReturn(Optional.of(new BranchReference(BRANCH_A, "ACTIVE")));
        when(branchReferenceClient.findById(any(UUID.class), anyString()))
                .thenReturn(Optional.of(new BranchReference(BRANCH_A, "ACTIVE")));
    }

    @Test
    void fullMakerCheckerApproveFlowCreatesAccountOnceAndProtectsAudit() throws Exception {
        String createBody = """
                {
                  "partyId": "%s",
                  "branchId": "%s",
                  "accountNumber": "0123456789",
                  "kycReference": "KYC-2026-0001",
                  "customerRequestReference": "REQ-2026-0001",
                  "note": "Retail payment account"
                }
                """.formatted(PARTY_ID, BRANCH_A);

        ResponseEntity<String> created = post(
                "/v1/account-opening-requests", createBody, "teller-tok", "req-key-1");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode createdJson = objectMapper.readTree(created.getBody());
        String requestId = createdJson.get("requestId").asText();
        assertThat(createdJson.get("status").asText()).isEqualTo("PENDING_APPROVAL");
        assertThat(createdJson.get("maskedAccountNumber").asText()).isEqualTo("****6789");
        assertThat(created.getBody()).doesNotContain("0123456789");

        // No account row created at request step
        assertThat(count("account_schema.account")).isZero();

        // Idempotent replay returns same requestId
        ResponseEntity<String> replay = post(
                "/v1/account-opening-requests", createBody, "teller-tok", "req-key-1");
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(objectMapper.readTree(replay.getBody()).get("requestId").asText())
                .isEqualTo(requestId);

        // Same key with different payload -> 409
        ResponseEntity<String> conflict = post(
                "/v1/account-opening-requests",
                createBody.replace("0123456789", "9999999999"),
                "teller-tok", "req-key-1");
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Branch B outsider cannot read Branch A request (404)
        ResponseEntity<String> branchBGet = get(
                "/v1/account-opening-requests/" + requestId, "branch-b-tok");
        assertThat(branchBGet.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Branch B outsider cannot approve Branch A request (403)
        ResponseEntity<String> branchBApprove = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"ok\"}",
                "branch-b-tok", "dec-b-1");
        assertThat(branchBApprove.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Initiator cannot self-approve (403 maker-checker violation)
        ResponseEntity<String> selfApprove = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"self\"}",
                "self-approver-tok", "dec-self-1");
        assertThat(selfApprove.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(selfApprove.getBody()).contains("ACCOUNT_OPENING.MAKER_CHECKER_VIOLATION");
        assertThat(count("account_schema.account")).isZero();

        // List returns masked summary scoped to branch
        ResponseEntity<String> listed = get(
                "/v1/account-opening-requests?branchId=" + BRANCH_A + "&status=PENDING_APPROVAL",
                "approver-tok");
        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(listed.getBody()).get("total").asLong()).isEqualTo(1);
        assertThat(listed.getBody()).contains("****6789").doesNotContain("0123456789");

        // Different approver approves -> account created atomically
        ResponseEntity<String> approved = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"KYC verified\"}",
                "approver-tok", "dec-key-1");
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode approvedJson = objectMapper.readTree(approved.getBody());
        assertThat(approvedJson.get("status").asText()).isEqualTo("COMPLETED");
        UUID accountId = UUID.fromString(approvedJson.get("accountId").asText());
        assertThat(count("account_schema.account")).isEqualTo(1);
        assertThat(count("account_schema.account_audit")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM account_schema.account_opening_audit WHERE request_id = ?::uuid",
                Integer.class, requestId)).isEqualTo(3);

        // Idempotent replay of approve returns same accountId
        ResponseEntity<String> approveReplay = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"KYC verified\"}",
                "approver-tok", "dec-key-1");
        assertThat(approveReplay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(approveReplay.getBody()).get("accountId").asText())
                .isEqualTo(accountId.toString());
        assertThat(count("account_schema.account")).isEqualTo(1);

        // Append-only audit trigger blocks UPDATE and DELETE
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE account_schema.account_opening_audit SET result = 'FAILED'"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                "DELETE FROM account_schema.account_opening_audit"))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void rejectRequiresReasonAndBlocksSubsequentApprove() throws Exception {
        String requestId = createRequest("0123456790", "req-reject-1");

        ResponseEntity<String> missingReason = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"REJECT\",\"reason\":\"   \"}",
                "approver-tok", "dec-rej-bad");
        assertThat(missingReason.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<String> rejected = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"REJECT\",\"reason\":\"Missing ID document\"}",
                "approver-tok", "dec-rej-1");
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(rejected.getBody()).get("status").asText())
                .isEqualTo("REJECTED");
        assertThat(count("account_schema.account")).isZero();

        ResponseEntity<String> lateApprove = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"retry\"}",
                "approver2-tok", "dec-late-1");
        assertThat(lateApprove.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void duplicateAccountNumberOnApproveRollsBackAndKeepsPendingApproval() throws Exception {
        String requestId = createRequest("0123456791", "req-dup-1");
        jdbc.update("""
                INSERT INTO account_schema.account
                    (account_id, account_number, party_id, account_type, status, currency)
                VALUES (?, '0123456791', ?, 'PAYMENT', 'ACTIVE', 'VND')
                """, UUID.randomUUID(), PARTY_ID);

        ResponseEntity<String> failed = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"KYC ok\"}",
                "approver-tok", "dec-dup-1");
        assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(failed.getBody()).contains("ACCOUNT.NUMBER_EXISTS");
        assertThat(jdbc.queryForObject(
                "SELECT status FROM account_schema.account_opening_request WHERE request_id = ?::uuid",
                String.class, requestId)).isEqualTo("PENDING_APPROVAL");
        assertThat(count("account_schema.account")).isEqualTo(1);
    }

    @Test
    void concurrentApprovesCreateExactlyOneAccount() throws Exception {
        String requestId = createRequest("0123456792", "req-race-1");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<ResponseEntity<String>> f1 = pool.submit(() -> {
                ready.countDown();
                go.await();
                return post("/v1/account-opening-requests/" + requestId + "/decisions",
                        "{\"decision\":\"APPROVE\",\"reason\":\"first\"}",
                        "approver-tok", "dec-race-1");
            });
            Future<ResponseEntity<String>> f2 = pool.submit(() -> {
                ready.countDown();
                go.await();
                return post("/v1/account-opening-requests/" + requestId + "/decisions",
                        "{\"decision\":\"APPROVE\",\"reason\":\"second\"}",
                        "approver2-tok", "dec-race-2");
            });
            ready.await();
            go.countDown();
            List<HttpStatus> statuses = List.of(
                    HttpStatus.valueOf(f1.get().getStatusCode().value()),
                    HttpStatus.valueOf(f2.get().getStatusCode().value()));
            assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);
            assertThat(count("account_schema.account")).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void inactivePartyOnApproveReturns422AndKeepsRequestPending() throws Exception {
        String requestId = createRequest("0123456793", "req-party-1");
        when(partyReferenceClient.findById(any(UUID.class), anyString()))
                .thenReturn(Optional.of(new PartyReference(PARTY_ID, "INDIVIDUAL", "BLOCKED")));

        ResponseEntity<String> failed = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"KYC ok\"}",
                "approver-tok", "dec-party-1");
        assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(count("account_schema.account")).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT status FROM account_schema.account_opening_request WHERE request_id = ?::uuid",
                String.class, requestId)).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void missingBranchReturns422AndCreatesNoRequest() throws Exception {
        when(branchReferenceClient.findById(any(UUID.class), anyString()))
                .thenReturn(Optional.empty());
        String body = """
                {
                  "partyId": "%s",
                  "branchId": "%s",
                  "accountNumber": "0123456794",
                  "kycReference": "KYC-2026-BR404",
                  "customerRequestReference": "REQ-2026-BR404"
                }
                """.formatted(PARTY_ID, BRANCH_A);

        ResponseEntity<String> response = post(
                "/v1/account-opening-requests", body, "teller-tok", "req-br-missing");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).contains("ACCOUNT_OPENING.BRANCH_NOT_ELIGIBLE");
        assertThat(count("account_schema.account_opening_request")).isZero();
    }

    @Test
    void inactiveBranchReturns422AndCreatesNoRequest() throws Exception {
        when(branchReferenceClient.findById(any(UUID.class), anyString()))
                .thenReturn(Optional.of(new BranchReference(BRANCH_A, "CLOSED")));
        String body = """
                {
                  "partyId": "%s",
                  "branchId": "%s",
                  "accountNumber": "0123456795",
                  "kycReference": "KYC-2026-BRINACT",
                  "customerRequestReference": "REQ-2026-BRINACT"
                }
                """.formatted(PARTY_ID, BRANCH_A);

        ResponseEntity<String> response = post(
                "/v1/account-opening-requests", body, "teller-tok", "req-br-inactive");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).contains("ACCOUNT_OPENING.BRANCH_NOT_ELIGIBLE");
        assertThat(count("account_schema.account_opening_request")).isZero();
    }

    @Test
    void branchServiceUnavailableReturns503AndCreatesNoRequest() throws Exception {
        when(branchReferenceClient.findById(any(UUID.class), anyString()))
                .thenThrow(new BranchReferenceClient.BranchServiceUnavailableException("timeout"));
        String body = """
                {
                  "partyId": "%s",
                  "branchId": "%s",
                  "accountNumber": "0123456796",
                  "kycReference": "KYC-2026-BR503",
                  "customerRequestReference": "REQ-2026-BR503"
                }
                """.formatted(PARTY_ID, BRANCH_A);

        ResponseEntity<String> response = post(
                "/v1/account-opening-requests", body, "teller-tok", "req-br-503");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).contains("BRANCH.SERVICE_UNAVAILABLE");
        assertThat(count("account_schema.account_opening_request")).isZero();
    }

    @Test
    void makerCanCancelPendingRequestAndRetryIdempotently() throws Exception {
        String requestId = createRequest("0123456797", "req-cancel-1");

        ResponseEntity<String> cancelled = post(
                "/v1/account-opening-requests/" + requestId + "/cancel",
                "", "teller-tok", "cancel-key-1");
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelled.getBody()).contains("\"status\":\"CANCELLED\"");

        ResponseEntity<String> replay = post(
                "/v1/account-opening-requests/" + requestId + "/cancel",
                "", "teller-tok", "cancel-key-1");
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(replay.getBody()).get("requestId").asText()).isEqualTo(requestId);

        assertThat(jdbc.queryForObject(
                "SELECT status FROM account_schema.account_opening_request WHERE request_id = ?::uuid",
                String.class, requestId)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM account_schema.account_opening_audit WHERE request_id = ?::uuid AND action = 'REQUEST_CANCELLED'",
                Integer.class, requestId)).isEqualTo(1);
    }

    @Test
    void onlyMakerCanCancelAndApprovedRequestCannotBeCancelled() throws Exception {
        String requestId = createRequest("0123456798", "req-cancel-2");

        ResponseEntity<String> notMaker = post(
                "/v1/account-opening-requests/" + requestId + "/cancel",
                "", "approver-tok", "cancel-key-2");
        assertThat(notMaker.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(notMaker.getBody()).contains("ACCOUNT_OPENING.REQUEST_NOT_MAKER");

        ResponseEntity<String> approved = post(
                "/v1/account-opening-requests/" + requestId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"KYC approved\"}",
                "approver-tok", "approve-cancel-2");
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> terminal = post(
                "/v1/account-opening-requests/" + requestId + "/cancel",
                "", "teller-tok", "cancel-key-3");
        assertThat(terminal.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(terminal.getBody()).contains("ACCOUNT_OPENING.INVALID_STATE");
    }

    private String createRequest(String accountNumber, String idempotencyKey) throws Exception {
        String body = """
                {
                  "partyId": "%s",
                  "branchId": "%s",
                  "accountNumber": "%s",
                  "kycReference": "KYC-2026-TEST",
                  "customerRequestReference": "REQ-2026-TEST"
                }
                """.formatted(PARTY_ID, BRANCH_A, accountNumber);
        ResponseEntity<String> created = post(
                "/v1/account-opening-requests", body, "teller-tok", idempotencyKey);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return objectMapper.readTree(created.getBody()).get("requestId").asText();
    }

    private void mockToken(String token, String subject, UUID userId, IdentityGrant... grants) {
        Jwt jwt = Jwt.withTokenValue(token)
                .header("alg", "none")
                .subject(subject)
                .issuer(ISSUER)
                .build();
        when(jwtDecoder.decode(token)).thenReturn(jwt);
        when(identityPrincipalClient.currentPrincipal(token))
                .thenReturn(new IdentityPrincipal(userId, null, List.of(grants)));
    }

    private ResponseEntity<String> post(String path, String body, String token, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        headers.set("Idempotency-Key", idempotencyKey);
        headers.set("X-Correlation-Id", "corr-1");
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private int count(String table) {
        Integer value = jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
        return value == null ? 0 : value;
    }
}
