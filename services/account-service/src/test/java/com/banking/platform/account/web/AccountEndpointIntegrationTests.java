package com.banking.platform.account.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.banking.platform.account.AccountServiceApplication;
import com.banking.platform.account.domain.AccountStatus;
import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.integration.IdentityGrant;
import com.banking.platform.account.integration.IdentityPrincipal;
import com.banking.platform.account.integration.IdentityPrincipalClient;
import com.banking.platform.account.integration.IdentityServiceUnavailableException;
import com.banking.platform.account.integration.LedgerBalance;
import com.banking.platform.account.integration.LedgerBalanceClient;
import com.banking.platform.account.integration.PartyReference;
import com.banking.platform.account.integration.PartyReferenceClient;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.util.List;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

@Testcontainers
@SpringBootTest(classes = AccountServiceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountEndpointIntegrationTests {
    @MockBean
    JwtDecoder jwtDecoder;
    @MockBean
    IdentityPrincipalClient identityPrincipalClient;
    @MockBean
    PartyReferenceClient partyReferenceClient;
    @MockBean
    LedgerBalanceClient ledgerBalanceClient;

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("account_test")
            .withInitScript("init-account-roles.sql");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("account.security.issuer-uri", () -> "https://issuer.example");
        registry.add("account.security.jwk-set-uri", () -> "https://issuer.example/jwks");
        registry.add("account.security.audience", () -> "account-service");
        registry.add("account.identity.base-url", () -> "http://localhost:8080");
        registry.add("account.identity.allow-http", () -> true);
        registry.add("account.party.base-url", () -> "http://localhost:8081");
        registry.add("account.party.allow-http", () -> true);
        registry.add("account.ledger.base-url", () -> "http://localhost:8086");
        registry.add("account.ledger.allow-http", () -> true);
        registry.add("spring.security.oauth2.client.registration.party-service.client-secret", () -> "test-secret");
        registry.add("spring.security.oauth2.client.provider.keycloak.token-uri",
                () -> "https://issuer.example/protocol/openid-connect/token");
    }

    @Autowired
    TestRestTemplate rest;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void createsAndTransitionsAccount() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject("tester")
                .issuer("https://issuer.example")
                .claim("account_permissions", List.of("account:create", "account:read", "account:manage"))
                .build();
        when(jwtDecoder.decode(anyString())).thenReturn(jwt);
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("test-token");

        UUID partyId = UUID.randomUUID();
        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(
                        UUID.randomUUID(),
                        partyId,
                        List.of(new IdentityGrant("account:create", "SELF", partyId.toString()))));
        when(partyReferenceClient.findById(partyId, "none")).thenReturn(Optional.of(
                new PartyReference(partyId, "INDIVIDUAL", "ACTIVE")));
        headers.set("Idempotency-Key", "account-create-" + UUID.randomUUID());
        CreateAccountRequest request = new CreateAccountRequest(partyId, "ACC-" + UUID.randomUUID().toString().substring(0, 8));

        var created = rest.postForEntity("/v1/accounts",
                new HttpEntity<>(request, headers), AccountStateResponse.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).isNotNull();
        assertThat(created.getBody().status()).isEqualTo(AccountStatus.ACTIVE);

        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(
                        UUID.randomUUID(),
                        partyId,
                        List.of(new IdentityGrant(
                                "account:manage", "ACCOUNT", created.getBody().accountId().toString()))));
        var blocked = rest.postForEntity("/v1/accounts/" + created.getBody().accountId() + "/block",
                new HttpEntity<>(new StateChangeRequest("risk hold"), headers), AccountStateResponse.class);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(blocked.getBody().status()).isEqualTo(AccountStatus.BLOCKED);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM account_schema.account_status_history",
                Integer.class)).isGreaterThanOrEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM account_schema.account_audit WHERE account_id = ?",
                Integer.class, created.getBody().accountId())).isEqualTo(1);
    }

    @Test
    void accountCreateRejectsLegacyGlobalPermissionWithoutIdentitySelfGrant() {
        UUID partyId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject("staff-subject")
                .issuer("https://issuer.example")
                .claim("account_permissions", List.of("account:create"))
                .build();
        when(jwtDecoder.decode(anyString())).thenReturn(jwt);
        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(UUID.randomUUID(), partyId, List.of()));
        HttpHeaders headers = bearerHeaders();
        headers.set("Idempotency-Key", "account-create-legacy-" + UUID.randomUUID());

        var response = rest.postForEntity(
                "/v1/accounts",
                new HttpEntity<>(new CreateAccountRequest(partyId, "ACC-" + UUID.randomUUID()), headers),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(partyReferenceClient, never()).findById(
                org.mockito.ArgumentMatchers.any(UUID.class), anyString());
    }

    @Test
    void customerCanReadOnlyAnAccountGrantedByIdentityService() {
        UUID partyId = UUID.randomUUID();
        Jwt jwt = staffJwt();
        when(jwtDecoder.decode(anyString())).thenReturn(jwt);
        when(identityPrincipalClient.currentPrincipal("test-token"))
                .thenReturn(new IdentityPrincipal(
                        UUID.randomUUID(),
                        partyId,
                        List.of(
                                new IdentityGrant("account:create", "SELF", partyId.toString()),
                                new IdentityGrant("account:read", "SELF", partyId.toString()))));
        HttpHeaders headers = bearerHeaders();
        headers.set("Idempotency-Key", "account-create-" + UUID.randomUUID());
        when(partyReferenceClient.findById(partyId, "none")).thenReturn(Optional.of(
                new PartyReference(partyId, "INDIVIDUAL", "ACTIVE")));
        CreateAccountRequest request = new CreateAccountRequest(
                partyId, "ACC-" + UUID.randomUUID().toString().substring(0, 8));

        var created = rest.postForEntity("/v1/accounts",
                new HttpEntity<>(request, headers), AccountResponse.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        var read = rest.exchange(
                "/v1/accounts/" + created.getBody().accountId(),
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(headers),
                AccountResponse.class,
                new Object[0]);

        assertThat(read.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(read.getBody().partyId()).isEqualTo(partyId);
    }

    @Test
    void customerCanReadExactPostedLedgerBalanceForOwnedAccount() throws Exception {
        UUID partyId = UUID.randomUUID();
        when(jwtDecoder.decode(anyString())).thenReturn(staffJwt());
        AccountResponse account = createAccount(
                partyId, "BAL-" + UUID.randomUUID().toString().substring(0, 8));
        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(
                        UUID.randomUUID(),
                        partyId,
                        List.of(new IdentityGrant("account:read", "SELF", partyId.toString()))));
        OffsetDateTime asOf = OffsetDateTime.parse("2026-12-21T12:00:00Z");
        when(ledgerBalanceClient.getBalance(account.accountId(), "none"))
                .thenReturn(new LedgerBalance(account.accountId(), "VND", new BigDecimal("125000.35"), asOf));

        var response = rest.exchange(
                "/v1/accounts/" + account.accountId() + "/balance",
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(bearerHeaders()),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = new ObjectMapper().readTree(response.getBody());
        assertThat(body.path("accountId").asText()).isEqualTo(account.accountId().toString());
        assertThat(body.path("currency").asText()).isEqualTo("VND");
        assertThat(body.path("postedBalance").asText()).isEqualTo("125000.35");
        assertThat(body.path("asOf").asText()).isEqualTo("2026-12-21T12:00:00Z");
        verify(ledgerBalanceClient).getBalance(account.accountId(), "none");
    }

    @Test
    void customerCannotReadAnotherPartysBalanceAndLedgerIsNotCalled() {
        UUID ownerPartyId = UUID.randomUUID();
        when(jwtDecoder.decode(anyString())).thenReturn(staffJwt());
        AccountResponse account = createAccount(
                ownerPartyId, "BAL-" + UUID.randomUUID().toString().substring(0, 8));
        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(
                        UUID.randomUUID(),
                        ownerPartyId,
                        List.of(new IdentityGrant("account:read", "SELF", UUID.randomUUID().toString()))));

        var response = rest.exchange(
                "/v1/accounts/" + account.accountId() + "/balance",
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(bearerHeaders()),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(ledgerBalanceClient, never()).getBalance(account.accountId(), "none");
    }

    @Test
    void ledgerFailureIsNotReturnedAsAZeroBalance() throws Exception {
        UUID partyId = UUID.randomUUID();
        when(jwtDecoder.decode(anyString())).thenReturn(staffJwt());
        AccountResponse account = createAccount(
                partyId, "BAL-" + UUID.randomUUID().toString().substring(0, 8));
        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(
                        UUID.randomUUID(),
                        partyId,
                        List.of(new IdentityGrant("account:read", "SELF", partyId.toString()))));
        when(ledgerBalanceClient.getBalance(account.accountId(), "none"))
                .thenThrow(new LedgerBalanceClient.LedgerBalanceUnavailableException(null));

        var response = rest.exchange(
                "/v1/accounts/" + account.accountId() + "/balance",
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(bearerHeaders()),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(new ObjectMapper().readTree(response.getBody()).has("postedBalance")).isFalse();
    }

    @Test
    void balanceEndpointRejectsRequestsWithoutBearerToken() {
        var response = rest.exchange(
                "/v1/accounts/" + UUID.randomUUID() + "/balance",
                org.springframework.http.HttpMethod.GET,
                HttpEntity.EMPTY,
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verify(ledgerBalanceClient, never()).getBalance(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void customerCannotReadAnAccountOutsideIdentityPartyScope() {
        UUID ownerPartyId = UUID.randomUUID();
        when(jwtDecoder.decode(anyString())).thenReturn(staffJwt());
        AccountResponse account = createAccount(
                ownerPartyId, "ACC-" + UUID.randomUUID().toString().substring(0, 8));
        when(identityPrincipalClient.currentPrincipal("test-token"))
                .thenReturn(new IdentityPrincipal(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        List.of(new IdentityGrant("account:read", "SELF", ownerPartyId.toString()))));
        HttpHeaders headers = bearerHeaders();

        var read = rest.exchange(
                "/v1/accounts/" + account.accountId(),
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class);

        assertThat(read.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void customerCanListOnlyOwnAccountsWithMaskedNumbersAndActualStatuses() throws Exception {
        UUID ownerPartyId = UUID.randomUUID();
        when(jwtDecoder.decode(anyString())).thenReturn(staffJwt());
        AccountResponse blocked = createAccount(ownerPartyId, "DEMO-ACC-OWNER-1234");
        AccountResponse closed = createAccount(ownerPartyId, "DEMO-ACC-OWNER-5678");
        AccountResponse other = createAccount(UUID.randomUUID(), "DEMO-ACC-OTHER-9876");
        jdbcTemplate.update("UPDATE account_schema.account SET status = 'BLOCKED' WHERE account_id = ?",
                blocked.accountId());
        jdbcTemplate.update("UPDATE account_schema.account SET status = 'CLOSED' WHERE account_id = ?",
                closed.accountId());

        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(
                        UUID.randomUUID(),
                        ownerPartyId,
                        List.of(new IdentityGrant("account:read", "SELF", ownerPartyId.toString()))));

        var response = rest.exchange(
                "/v1/accounts?partyId=" + other.partyId(),
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(bearerHeaders()),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode accounts = new ObjectMapper().readTree(response.getBody()).path("accounts");
        assertThat(accounts).hasSize(2);
        List<JsonNode> listedAccounts = List.of(accounts.get(0), accounts.get(1));
        assertThat(listedAccounts)
                .extracting(account -> account.path("accountId").asText())
                .containsExactlyInAnyOrder(blocked.accountId().toString(), closed.accountId().toString());
        assertThat(listedAccounts)
                .extracting(account -> account.path("status").asText())
                .containsExactlyInAnyOrder("BLOCKED", "CLOSED");
        assertThat(listedAccounts).anySatisfy(account -> {
            assertThat(account.path("accountId").asText()).isEqualTo(blocked.accountId().toString());
            assertThat(account.path("maskedAccountNumber").asText()).endsWith("1234");
        });
        assertThat(listedAccounts).anySatisfy(account -> {
            assertThat(account.path("accountId").asText()).isEqualTo(closed.accountId().toString());
            assertThat(account.path("maskedAccountNumber").asText()).endsWith("5678");
        });
        assertThat(listedAccounts).allSatisfy(account -> {
            assertThat(account.path("maskedAccountNumber").asText()).startsWith("****");
            assertThat(account.path("accountType").asText()).isEqualTo("PAYMENT");
            assertThat(account.path("currency").asText()).isEqualTo("VND");
            assertThat(account.has("partyId")).isFalse();
            assertThat(account.has("createdAt")).isFalse();
            assertThat(account.has("balance")).isFalse();
            assertThat(account.path("accountId").asText()).isNotEqualTo(other.accountId().toString());
        });
    }

    @Test
    void customerWithNoAccountsGetsAnEmptySuccessfulList() throws Exception {
        UUID partyId = UUID.randomUUID();
        when(jwtDecoder.decode(anyString())).thenReturn(staffJwt());
        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(
                        UUID.randomUUID(),
                        partyId,
                        List.of(new IdentityGrant("account:read", "SELF", partyId.toString()))));

        var response = rest.exchange(
                "/v1/accounts",
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(bearerHeaders()),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new ObjectMapper().readTree(response.getBody()).path("accounts")).isEmpty();
    }

    @Test
    void customerWithoutSelfReadGrantIsDeniedFromAccountList() {
        UUID partyId = UUID.randomUUID();
        when(jwtDecoder.decode(anyString())).thenReturn(staffJwt());
        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(
                        UUID.randomUUID(),
                        partyId,
                        List.of(new IdentityGrant("account:manage", "SELF", partyId.toString()))));

        var response = rest.exchange(
                "/v1/accounts",
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(bearerHeaders()),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void accountListRejectsRequestsWithoutBearerToken() {
        var response = rest.exchange(
                "/v1/accounts",
                org.springframework.http.HttpMethod.GET,
                HttpEntity.EMPTY,
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void returnsAccessDeniedWhenIdentityMappingIsMissing() throws Exception {
        when(jwtDecoder.decode(anyString())).thenReturn(staffJwt());
        when(identityPrincipalClient.currentPrincipal("test-token"))
                .thenThrow(new org.springframework.security.access.AccessDeniedException(
                        "Identity mapping is not active"));

        var response = rest.exchange(
                "/v1/accounts",
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(bearerHeaders()),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().toString())
                .contains("application/problem+json");
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(response.getBody()).path("code").asText())
                .isEqualTo("AUTH.ACCESS_DENIED");
    }

    @Test
    void accountListFailsClosedWhenIdentityServiceIsUnavailable() {
        when(jwtDecoder.decode(anyString())).thenReturn(staffJwt());
        when(identityPrincipalClient.currentPrincipal("test-token"))
                .thenThrow(new IdentityServiceUnavailableException());

        var response = rest.exchange(
                "/v1/accounts",
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(bearerHeaders()),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void retailSeedEndpointIsLimitedToItsDedicatedServiceRoleAndIdempotent() {
        UUID partyId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("seed-token")
                .header("alg", "none")
                .issuer("https://issuer.example")
                .subject("seed-client")
                .claim("resource_access", java.util.Map.of(
                        "account-service",
                        java.util.Map.of("roles", List.of("account-retail-seed-create"))))
                .build();
        when(jwtDecoder.decode("seed-token")).thenReturn(jwt);
        when(partyReferenceClient.findById(partyId, "retail-seed-test-correlation")).thenReturn(Optional.of(
                new PartyReference(partyId, "INDIVIDUAL", "ACTIVE")));
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("seed-token");
        headers.set("Idempotency-Key", "retail-seed-DEMO-CUST-001");
        headers.set("X-Correlation-ID", "retail-seed-test-correlation");
        var request = new RetailSeedAccountController.RetailSeedAccountRequest("DEMO-CUST-001", partyId);

        var first = rest.postForEntity("/internal/v1/accounts/retail-seeds",
                new HttpEntity<>(request, headers), AccountResponse.class);
        var replay = rest.postForEntity("/internal/v1/accounts/retail-seeds",
                new HttpEntity<>(request, headers), AccountResponse.class);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(first.getBody()).isNotNull();
        assertThat(first.getBody().createdAt()).isNotNull();
        assertThat(first.getBody().updatedAt()).isNotNull();
        assertThat(first.getBody().accountId()).isEqualTo(replay.getBody().accountId());
        assertThat(first.getBody().accountNumber()).isEqualTo("DEMO-ACC-CUST-001");
        assertThat(first.getBody().createdAt()).isEqualTo(replay.getBody().createdAt());
        assertThat(first.getBody().updatedAt()).isEqualTo(replay.getBody().updatedAt());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM account_schema.account
                WHERE account_number = 'DEMO-ACC-CUST-001'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM account_schema.account_idempotency_record
                WHERE idempotency_key = 'retail-seed-DEMO-CUST-001'
                  AND response_body IS NOT NULL
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM account_schema.account_audit
                WHERE account_id = ?
                """, Integer.class, first.getBody().accountId())).isEqualTo(1);
        verify(partyReferenceClient).findById(partyId, "retail-seed-test-correlation");
    }

    @Test
    void createsOnlyTheFixedSecondaryRetailSeedAccountForAnActiveIndividualParty() {
        UUID partyId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("seed-token")
                .header("alg", "none")
                .issuer("https://issuer.example")
                .subject("seed-client")
                .claim("resource_access", java.util.Map.of(
                        "account-service",
                        java.util.Map.of("roles", List.of("account-retail-seed-create"))))
                .build();
        when(jwtDecoder.decode("seed-token")).thenReturn(jwt);
        when(partyReferenceClient.findById(partyId, "retail-seed-secondary-correlation"))
                .thenReturn(Optional.of(new PartyReference(partyId, "INDIVIDUAL", "ACTIVE")));
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("seed-token");
        headers.set("Idempotency-Key", "retail-seed-secondary-DEMO-CUST-001");
        headers.set("X-Correlation-ID", "retail-seed-secondary-correlation");
        var request = new RetailSeedAccountController.RetailSeedAccountRequest(
                "DEMO-CUST-001-SECONDARY", partyId);

        var first = rest.postForEntity("/internal/v1/accounts/retail-seeds",
                new HttpEntity<>(request, headers), AccountResponse.class);
        var replay = rest.postForEntity("/internal/v1/accounts/retail-seeds",
                new HttpEntity<>(request, headers), AccountResponse.class);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(first.getBody()).isNotNull();
        assertThat(first.getBody().accountId()).isEqualTo(replay.getBody().accountId());
        assertThat(first.getBody().accountNumber()).isEqualTo("DEMO-ACC-CUST-002");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM account_schema.account
                WHERE account_number = 'DEMO-ACC-CUST-002' AND party_id = ?
                """, Integer.class, partyId)).isEqualTo(1);
        verify(partyReferenceClient).findById(partyId, "retail-seed-secondary-correlation");
    }

    @Test
    void retailSeedEndpointRejectsCallerChosenSeedCodesAndAccountNumbers() {
        UUID partyId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("seed-token")
                .header("alg", "none")
                .issuer("https://issuer.example")
                .subject("seed-client")
                .claim("resource_access", java.util.Map.of(
                        "account-service",
                        java.util.Map.of("roles", List.of("account-retail-seed-create"))))
                .build();
        when(jwtDecoder.decode("seed-token")).thenReturn(jwt);
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("seed-token");
        headers.set("Idempotency-Key", "retail-seed-arbitrary-rejected");

        var response = rest.postForEntity("/internal/v1/accounts/retail-seeds",
                new HttpEntity<>(
                        new RetailSeedAccountController.RetailSeedAccountRequest(
                                "CUSTOM-SEED-ACCOUNT-999", partyId),
                        headers),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM account_schema.account_idempotency_record
                WHERE idempotency_key = 'retail-seed-arbitrary-rejected'
                """, Integer.class)).isZero();
    }

    private Jwt staffJwt() {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject("staff-subject")
                .issuer("https://issuer.example")
                .claim("account_permissions", List.of("account:create"))
                .build();
    }

    private HttpHeaders bearerHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("test-token");
        return headers;
    }

    private AccountResponse createAccount(UUID partyId, String accountNumber) {
        when(identityPrincipalClient.currentPrincipal("test-token")).thenReturn(
                new IdentityPrincipal(
                        UUID.randomUUID(),
                        partyId,
                        List.of(new IdentityGrant("account:create", "SELF", partyId.toString()))));
        when(partyReferenceClient.findById(partyId, "none"))
                .thenReturn(Optional.of(new PartyReference(partyId, "INDIVIDUAL", "ACTIVE")));
        HttpHeaders headers = bearerHeaders();
        headers.set("Idempotency-Key", "account-create-" + UUID.randomUUID());
        var response = rest.postForEntity(
                "/v1/accounts",
                new HttpEntity<>(new CreateAccountRequest(partyId, accountNumber), headers),
                AccountResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private record AccountStateResponse(UUID accountId, AccountStatus status) {}
}
