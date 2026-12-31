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
class AccountLifecycleEndpointIntegrationTests {
    private static final String ISSUER = "https://issuer.example";
    private static final UUID BRANCH_A = UUID.fromString("b1000000-0000-4000-8000-000000000001");
    private static final UUID BRANCH_B = UUID.fromString("b2000000-0000-4000-8000-000000000002");
    private static final UUID TELLER_ID = UUID.fromString("11000000-0000-4000-8000-000000000001");
    private static final UUID APPROVER_ID = UUID.fromString("22000000-0000-4000-8000-000000000002");
    private static final UUID APPROVER_2_ID = UUID.fromString("33000000-0000-4000-8000-000000000003");
    private static final UUID PARTY_ID = UUID.fromString("c1000000-0000-4000-8000-000000000001");
    private static final UUID ACCOUNT_ID = UUID.fromString("d1000000-0000-4000-8000-000000000001");

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("account_lifecycle_test")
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
                    account_schema.account_lifecycle_audit,
                    account_schema.account_lifecycle_idempotency_record,
                    account_schema.account_lifecycle_request,
                    account_schema.account_opening_audit,
                    account_schema.account_opening_idempotency_record,
                    account_schema.account_opening_request,
                    account_schema.account_audit,
                    account_schema.account_idempotency_record,
                    account_schema.account_status_history,
                    account_schema.account
                CASCADE
                """);
        jdbc.update("""
                INSERT INTO account_schema.account
                    (account_id, account_number, party_id, account_type, status, currency)
                VALUES (?, '0123456789', ?, 'PAYMENT', 'ACTIVE', 'VND')
                """, ACCOUNT_ID, PARTY_ID);

        mockToken("teller-tok", "teller-sub", TELLER_ID,
                new IdentityGrant("account-lifecycle:request", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-lifecycle:read", "BRANCH", BRANCH_A.toString()));
        mockToken("approver-tok", "approver-sub", APPROVER_ID,
                new IdentityGrant("account-lifecycle:approve", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-lifecycle:read", "BRANCH", BRANCH_A.toString()));
        mockToken("approver2-tok", "approver2-sub", APPROVER_2_ID,
                new IdentityGrant("account-lifecycle:approve", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-lifecycle:read", "BRANCH", BRANCH_A.toString()));
        mockToken("self-approver-tok", "self-approver-sub", TELLER_ID,
                new IdentityGrant("account-lifecycle:request", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-lifecycle:approve", "BRANCH", BRANCH_A.toString()),
                new IdentityGrant("account-lifecycle:read", "BRANCH", BRANCH_A.toString()));
        mockToken("branch-b-tok", "branch-b-sub", APPROVER_2_ID,
                new IdentityGrant("account-lifecycle:approve", "BRANCH", BRANCH_B.toString()),
                new IdentityGrant("account-lifecycle:read", "BRANCH", BRANCH_B.toString()));

        when(branchReferenceClient.findById(any(UUID.class), anyString()))
                .thenReturn(Optional.of(new BranchReference(BRANCH_A, "ACTIVE")));
    }

    @Test
    void fullBlockUnblockCloseMakerCheckerFlowAndAuditImmutability() throws Exception {
        // 1. BLOCK ACTIVE -> BLOCKED
        String blockReqId = createLifecycleRequest("BLOCK", "Suspected fraud", "lc-block-1");

        // Duplicate pending request on same account -> 409
        ResponseEntity<String> dupPending = post(
                "/v1/account-lifecycle-requests",
                createBody("CLOSE", "Attempt duplicate"),
                "teller-tok", "lc-dup-1");
        assertThat(dupPending.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(dupPending.getBody()).contains("ACCOUNT_LIFECYCLE.PENDING_REQUEST_EXISTS");

        // Cross-branch read -> 404, approve -> 403
        assertThat(get("/v1/account-lifecycle-requests/" + blockReqId, "branch-b-tok").getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(post("/v1/account-lifecycle-requests/" + blockReqId + "/decisions",
                "{\"decision\":\"APPROVE\"}", "branch-b-tok", "lc-b-1").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        // Self-approval blocked -> 403 maker-checker
        ResponseEntity<String> selfApprove = post(
                "/v1/account-lifecycle-requests/" + blockReqId + "/decisions",
                "{\"decision\":\"APPROVE\"}", "self-approver-tok", "lc-self-1");
        assertThat(selfApprove.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(selfApprove.getBody()).contains("ACCOUNT_OPENING.MAKER_CHECKER_VIOLATION");

        // Approve BLOCK
        ResponseEntity<String> blockApproved = post(
                "/v1/account-lifecycle-requests/" + blockReqId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"Verified alert\"}",
                "approver-tok", "lc-block-dec-1");
        assertThat(blockApproved.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode blockJson = objectMapper.readTree(blockApproved.getBody());
        assertThat(blockJson.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(blockJson.get("maskedAccountNumber").asText()).isEqualTo("****6789");
        assertThat(blockApproved.getBody()).doesNotContain("0123456789");
        assertThat(accountStatus()).isEqualTo("BLOCKED");

        // 2. UNBLOCK BLOCKED -> ACTIVE
        String unblockReqId = createLifecycleRequest("UNBLOCK", "Customer verified", "lc-unblock-1");
        assertThat(post("/v1/account-lifecycle-requests/" + unblockReqId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"Cleared\"}",
                "approver-tok", "lc-unblock-dec-1").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(accountStatus()).isEqualTo("ACTIVE");

        // 3. CLOSE ACTIVE -> CLOSED (terminal)
        String closeReqId = createLifecycleRequest("CLOSE", "Customer requested", "lc-close-1");
        assertThat(post("/v1/account-lifecycle-requests/" + closeReqId + "/decisions",
                "{\"decision\":\"APPROVE\",\"reason\":\"Closed per request\"}",
                "approver-tok", "lc-close-dec-1").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(accountStatus()).isEqualTo("CLOSED");
        assertThat(count("account_schema.account_status_history")).isEqualTo(3);

        // Cannot transition out of CLOSED
        ResponseEntity<String> afterClose = post(
                "/v1/account-lifecycle-requests",
                createBody("UNBLOCK", "Try reopen"),
                "teller-tok", "lc-reopen-1");
        assertThat(afterClose.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(afterClose.getBody()).contains("ACCOUNT.INVALID_TRANSITION");

        // Audit table is append-only
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE account_schema.account_lifecycle_audit SET result = 'FAILED'"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                "DELETE FROM account_schema.account_lifecycle_audit"))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void concurrentApprovesTransitionExactlyOnce() throws Exception {
        String requestId = createLifecycleRequest("BLOCK", "Race condition check", "lc-race-create");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<ResponseEntity<String>> f1 = pool.submit(() -> {
                ready.countDown();
                go.await();
                return post("/v1/account-lifecycle-requests/" + requestId + "/decisions",
                        "{\"decision\":\"APPROVE\",\"reason\":\"first\"}",
                        "approver-tok", "lc-race-1");
            });
            Future<ResponseEntity<String>> f2 = pool.submit(() -> {
                ready.countDown();
                go.await();
                return post("/v1/account-lifecycle-requests/" + requestId + "/decisions",
                        "{\"decision\":\"APPROVE\",\"reason\":\"second\"}",
                        "approver2-tok", "lc-race-2");
            });
            ready.await();
            go.countDown();
            List<HttpStatus> statuses = List.of(
                    HttpStatus.valueOf(f1.get().getStatusCode().value()),
                    HttpStatus.valueOf(f2.get().getStatusCode().value()));
            assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);
            assertThat(accountStatus()).isEqualTo("BLOCKED");
            assertThat(count("account_schema.account_status_history")).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void rejectRequiresReasonAndLeavesAccountActive() throws Exception {
        String requestId = createLifecycleRequest("BLOCK", "Review needed", "lc-rej-create");

        assertThat(post("/v1/account-lifecycle-requests/" + requestId + "/decisions",
                "{\"decision\":\"REJECT\",\"reason\":\"  \"}",
                "approver-tok", "lc-rej-bad").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<String> rejected = post(
                "/v1/account-lifecycle-requests/" + requestId + "/decisions",
                "{\"decision\":\"REJECT\",\"reason\":\"Insufficient evidence\"}",
                "approver-tok", "lc-rej-ok");
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(rejected.getBody()).get("status").asText()).isEqualTo("REJECTED");
        assertThat(accountStatus()).isEqualTo("ACTIVE");
        assertThat(count("account_schema.account_status_history")).isZero();
    }

    private String createLifecycleRequest(String action, String reason, String key) throws Exception {
        ResponseEntity<String> created = post(
                "/v1/account-lifecycle-requests", createBody(action, reason), "teller-tok", key);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return objectMapper.readTree(created.getBody()).get("requestId").asText();
    }

    private String createBody(String action, String reason) {
        return """
                {
                  "accountId": "%s",
                  "branchId": "%s",
                  "action": "%s",
                  "reason": "%s"
                }
                """.formatted(ACCOUNT_ID, BRANCH_A, action, reason);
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

    private ResponseEntity<String> post(String path, String body, String token, String key) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        headers.set("Idempotency-Key", key);
        headers.set("X-Correlation-Id", "corr-lc-1");
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private String accountStatus() {
        return jdbc.queryForObject(
                "SELECT status FROM account_schema.account WHERE account_id = ?::uuid",
                String.class, ACCOUNT_ID.toString());
    }

    private int count(String table) {
        Integer value = jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
        return value == null ? 0 : value;
    }
}
