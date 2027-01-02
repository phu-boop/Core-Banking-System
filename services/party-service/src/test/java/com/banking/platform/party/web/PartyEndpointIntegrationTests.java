package com.banking.platform.party.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.banking.platform.party.integration.IdentityGrant;
import com.banking.platform.party.integration.IdentityPrincipal;
import com.banking.platform.party.integration.IdentityPrincipalClient;
import com.banking.platform.party.integration.IdentityServiceUnavailableException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PartyEndpointIntegrationTests {
    private static final String MIGRATOR = "party_service_migrator";
    private static final String APP = "party_service_app";
    private static final String MIGRATOR_PASSWORD = UUID.randomUUID().toString();
    private static final String APP_PASSWORD = UUID.randomUUID().toString();
    private static final String ISSUER = "https://idp.example/realms/banking";
    private static final String AUDIENCE = "party-api";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17.12")
                    .withDatabaseName("party_test")
                    .withUsername("postgres")
                    .withPassword("test-admin-password");

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ObjectMapper objectMapper;
    @MockitoBean
    private JwtDecoder jwtDecoder;
    @MockitoBean
    private IdentityPrincipalClient identityPrincipalClient;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> APP);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
        registry.add("party.database.url", POSTGRES::getJdbcUrl);
        registry.add("party.database.username", () -> APP);
        registry.add("party.database.password", () -> APP_PASSWORD);
        registry.add("party.security.issuer-uri", () -> ISSUER);
        registry.add("party.security.jwk-set-uri", () -> "https://idp.example/realms/banking/certs");
        registry.add("party.security.audience", () -> AUDIENCE);
        registry.add("party.identity.base-url", () -> "http://localhost:8080");
        registry.add("party.identity.allow-http", () -> true);
    }

    @BeforeAll
    static void provision() throws Exception {
        POSTGRES.execInContainer("psql", "-v", "ON_ERROR_STOP=1", "-U", "postgres",
                "-d", "party_test", "-c",
                "CREATE ROLE " + MIGRATOR + " LOGIN PASSWORD '" + MIGRATOR_PASSWORD + "';"
                        + "CREATE ROLE " + APP + " LOGIN PASSWORD '" + APP_PASSWORD + "';"
                        + "CREATE SCHEMA party_schema AUTHORIZATION " + MIGRATOR + ";"
                        + "REVOKE ALL ON SCHEMA party_schema FROM PUBLIC;"
                        + "GRANT USAGE ON SCHEMA party_schema TO " + APP + ";");
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD)
                .schemas("party_schema")
                .defaultSchema("party_schema")
                .createSchemas(false)
                .locations("classpath:db/migration")
                .load()
                .migrate();
        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), "postgres", "test-admin-password");
                var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA other_service_schema AUTHORIZATION postgres");
            statement.execute("CREATE TABLE other_service_schema.private_probe (id UUID PRIMARY KEY)");
        }
    }

    @BeforeEach
    void mockToken() {
        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD);
                var statement = connection.createStatement()) {
            statement.execute("TRUNCATE TABLE party_schema.idempotency_record, "
                    + "party_schema.party_audit, party_schema.individual_profile, party_schema.party");
        } catch (Exception exception) {
            throw new IllegalStateException("Could not reset Party test data", exception);
        }
        when(jwtDecoder.decode("staff-token")).thenReturn(jwt(
                "staff-token", "staff-subject", List.of("create", "read", "update")));
        when(jwtDecoder.decode("party-reference-token")).thenReturn(jwtWithRole(
                "party-reference-token", "party-reference-subject",
                "party-reference-reader"));
        when(jwtDecoder.decode("party-seed-token")).thenReturn(jwtWithRole(
                "party-seed-token", "party-seed-subject",
                "party-customer-seed-create"));
        when(jwtDecoder.decode("no-role-token")).thenReturn(jwt(
                "no-role-token", "no-role-subject", List.of()));
    }

    @Test
    void createIsIdempotentAndReplayDoesNotCreateDuplicate() throws Exception {
        String body = """
                {"partyType":"INDIVIDUAL","displayName":"Test Customer","managingBranchId":"c31ed50c-efba-4baf-bba4-2c2e5f6b8f1b",
                 "individualProfile":{"firstName":"Test","lastName":"Customer","dateOfBirth":"1990-01-01","nationalIdHash":"0123456789abcdef0123456789abcdef"}}
                """;
        HttpHeaders headers = bearerHeaders("staff-token", "create-key");
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> request = new HttpEntity<>(body, headers);

        ResponseEntity<String> first = restTemplate.postForEntity("/v1/customers", request, String.class);
        ResponseEntity<String> replay = restTemplate.postForEntity("/v1/customers", request, String.class);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode firstBody = objectMapper.readTree(first.getBody());
        JsonNode replayBody = objectMapper.readTree(replay.getBody());
        assertThat(replayBody.get("partyId").asText()).isEqualTo(firstBody.get("partyId").asText());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM party_schema.party", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM party_schema.party_audit", Integer.class)).isEqualTo(1);
    }

    @Test
    void idempotencyConflictAndStaleVersionAreRejected() throws Exception {
        HttpHeaders headers = bearerHeaders("staff-token", "conflict-key");
        headers.setContentType(MediaType.APPLICATION_JSON);
        String firstBody = """
                {"partyType":"ORGANIZATION","displayName":"Organization A","managingBranchId":null}
                """;
        ResponseEntity<String> first = restTemplate.postForEntity(
                "/v1/customers", new HttpEntity<>(firstBody, headers), String.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        String differentBody = """
                {"partyType":"ORGANIZATION","displayName":"Organization B","managingBranchId":null}
                """;
        ResponseEntity<String> conflict = restTemplate.postForEntity(
                "/v1/customers", new HttpEntity<>(differentBody, headers), String.class);
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        UUID partyId = UUID.fromString(objectMapper.readTree(first.getBody()).get("partyId").asText());
        String updateToken = "party-update-" + partyId;
        when(jwtDecoder.decode(updateToken)).thenReturn(jwtWithPartyGrant(
                updateToken, "staff-subject", List.of("update"),
                "party:update", partyId));
        when(identityPrincipalClient.currentPrincipal(updateToken)).thenReturn(
                identityPrincipal(partyId,
                        new IdentityGrant("party:update", "SELF", partyId.toString())));
        HttpHeaders patchHeaders = bearerHeaders(updateToken, null);
        patchHeaders.setContentType(MediaType.APPLICATION_JSON);
        String patch = """
                {"displayName":"Organization A Updated","managingBranchId":null,"version":0}
                """;
        ResponseEntity<String> updated = restTemplate.exchange(
                "/v1/customers/" + partyId, HttpMethod.PATCH,
                new HttpEntity<>(patch, patchHeaders), String.class);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> stale = restTemplate.exchange(
                "/v1/customers/" + partyId, HttpMethod.PATCH,
                new HttpEntity<>(patch, patchHeaders), String.class);
        assertThat(stale.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void customerReadRequiresMatchingPartyScope() throws Exception {
        UUID partyId = UUID.randomUUID();
        UUID otherPartyId = UUID.randomUUID();
        insertParty(partyId, "Scoped Customer");
        String scopedToken = "party-read-" + partyId;
        String wrongScopeToken = "party-read-wrong-" + partyId;
        String unsupportedScopeToken = "party-read-party-scope-" + partyId;
        when(jwtDecoder.decode(scopedToken)).thenReturn(jwtWithPartyGrant(
                scopedToken, "customer-subject", List.of("read"),
                "party:read", partyId));
        when(identityPrincipalClient.currentPrincipal(scopedToken)).thenReturn(
                identityPrincipal(partyId,
                        new IdentityGrant("party:read", "SELF", partyId.toString())));
        when(jwtDecoder.decode(wrongScopeToken)).thenReturn(jwtWithPartyGrant(
                wrongScopeToken, "other-subject", List.of("read"),
                "party:read", otherPartyId));
        when(identityPrincipalClient.currentPrincipal("staff-token"))
                .thenReturn(identityPrincipal(partyId));
        when(identityPrincipalClient.currentPrincipal(wrongScopeToken)).thenReturn(
                identityPrincipal(otherPartyId,
                        new IdentityGrant("party:read", "SELF", otherPartyId.toString())));
        when(jwtDecoder.decode(unsupportedScopeToken)).thenReturn(jwtWithPartyGrant(
                unsupportedScopeToken, "customer-subject", List.of("read"),
                "party:read", partyId));
        when(identityPrincipalClient.currentPrincipal(unsupportedScopeToken)).thenReturn(
                identityPrincipal(partyId,
                        new IdentityGrant("party:read", "PARTY", partyId.toString())));

        ResponseEntity<String> allowed = restTemplate.exchange(
                "/v1/customers/" + partyId, HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(scopedToken)), String.class);
        ResponseEntity<String> missingScope = restTemplate.exchange(
                "/v1/customers/" + partyId, HttpMethod.GET,
                new HttpEntity<>(bearerHeaders("staff-token")), String.class);
        ResponseEntity<String> wrongScope = restTemplate.exchange(
                "/v1/customers/" + partyId, HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(wrongScopeToken)), String.class);
        ResponseEntity<String> unsupportedScope = restTemplate.exchange(
                "/v1/customers/" + partyId, HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(unsupportedScopeToken)), String.class);

        assertThat(allowed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(allowed.getBody()).contains("Scoped Customer");
        assertThat(missingScope.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(missingScope.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        JsonNode problem = objectMapper.readTree(missingScope.getBody());
        assertThat(problem.get("code").asText()).isEqualTo("AUTH.ACCESS_DENIED");
        assertThat(problem.get("type").asText())
                .isEqualTo("https://problems.core-banking.internal/v1/auth/access-denied");
        assertThat(problem.get("correlationId").asText())
                .isEqualTo(missingScope.getHeaders().getFirst("X-Correlation-Id"));
        assertThat(wrongScope.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(wrongScope.getBody()).get("code").asText())
                .isEqualTo("AUTH.ACCESS_DENIED");
        assertThat(unsupportedScope.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(unsupportedScope.getBody()).get("code").asText())
                .isEqualTo("AUTH.ACCESS_DENIED");
    }

    @Test
    void customerUpdateRejectsAGrantForAnotherParty() {
        UUID partyId = UUID.randomUUID();
        UUID otherPartyId = UUID.randomUUID();
        insertParty(partyId, "Original Name");
        String token = "party-update-wrong-" + partyId;
        when(jwtDecoder.decode(token)).thenReturn(jwtWithPartyGrant(
                token, "other-subject", List.of("update"),
                "party:update", otherPartyId));
        when(identityPrincipalClient.currentPrincipal(token)).thenReturn(
                identityPrincipal(otherPartyId,
                        new IdentityGrant("party:update", "SELF", otherPartyId.toString())));
        HttpHeaders headers = bearerHeaders(token, null);
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = """
                {"displayName":"Unauthorized Change","managingBranchId":null,"version":0}
                """;

        ResponseEntity<String> denied = restTemplate.exchange(
                "/v1/customers/" + partyId, HttpMethod.PATCH,
                new HttpEntity<>(body, headers), String.class);

        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT display_name FROM party_schema.party WHERE party_id = ?",
                String.class, partyId)).isEqualTo("Original Name");
    }

    @Test
    void revokedIdentityGrantIsNotRestoredByAStaleJwtPartyGrant() {
        UUID partyId = UUID.randomUUID();
        insertParty(partyId, "Original Name");
        String token = "party-update-stale-" + partyId;
        when(jwtDecoder.decode(token)).thenReturn(jwtWithPartyGrant(
                token, "customer-subject", List.of("update"),
                "party:update", partyId));
        when(identityPrincipalClient.currentPrincipal(token)).thenReturn(identityPrincipal(partyId));
        HttpHeaders headers = bearerHeaders(token, null);
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = """
                {"displayName":"Unauthorized Change","managingBranchId":null,"version":0}
                """;

        ResponseEntity<String> denied = restTemplate.exchange(
                "/v1/customers/" + partyId, HttpMethod.PATCH,
                new HttpEntity<>(body, headers), String.class);

        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT display_name FROM party_schema.party WHERE party_id = ?",
                String.class, partyId)).isEqualTo("Original Name");
    }

    @Test
    void identityAuthorizationOutageFailsClosed() {
        UUID partyId = UUID.randomUUID();
        String token = "identity-unavailable";
        when(jwtDecoder.decode(token)).thenReturn(jwtWithPartyGrant(
                token, "customer-subject", List.of("read"),
                "party:read", partyId));
        when(identityPrincipalClient.currentPrincipal(token))
                .thenThrow(new IdentityServiceUnavailableException());

        ResponseEntity<String> unavailable = restTemplate.exchange(
                "/v1/customers/" + partyId, HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)), String.class);

        assertThat(unavailable.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void privatePartyReferenceRequiresAndEnforcesTheDedicatedRole() {
        UUID partyId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO party_schema.party
                    (party_id, party_type, status, display_name, managing_branch_id, version)
                VALUES (?, 'INDIVIDUAL', 'ACTIVE', 'Private Reference', NULL, 0)
                """, partyId);

        ResponseEntity<String> denied = restTemplate.exchange(
                "/internal/v1/parties/" + partyId + "/reference",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders("no-role-token")),
                String.class);
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> allowed = restTemplate.exchange(
                "/internal/v1/parties/" + partyId + "/reference",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders("party-reference-token")),
                String.class);
        assertThat(allowed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(allowed.getBody())
                .contains(partyId.toString())
                .contains("\"partyType\":\"INDIVIDUAL\"")
                .contains("\"status\":\"ACTIVE\"");
        assertThat(allowed.getBody())
                .doesNotContain("displayName")
                .doesNotContain("managingBranchId");
    }

    @Test
    void retailSeedEndpointCreatesOnlyTheApprovedPartyAndReplaysIdempotently() throws Exception {
        String body = """
                {"seedCode":"DEMO-CUST-001"}
                """;
        HttpHeaders headers = bearerHeaders("party-seed-token", "retail-seed-DEMO-CUST-001");
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> request = new HttpEntity<>(body, headers);

        ResponseEntity<String> first = restTemplate.postForEntity(
                "/internal/v1/parties/retail-seeds", request, String.class);
        jdbcTemplate.update("""
                UPDATE party_schema.idempotency_record
                SET expires_at = ?
                WHERE actor = ? AND operation = 'PARTY_CREATE'
                  AND business_scope = 'CUSTOMER' AND idempotency_key = ?
                """, java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
                ISSUER + "/party-seed-subject", "retail-seed-DEMO-CUST-001");
        ResponseEntity<String> replay = restTemplate.postForEntity(
                "/internal/v1/parties/retail-seeds", request, String.class);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode firstBody = objectMapper.readTree(first.getBody());
        JsonNode replayBody = objectMapper.readTree(replay.getBody());
        assertThat(firstBody.get("partyType").asText()).isEqualTo("INDIVIDUAL");
        assertThat(firstBody.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(firstBody.get("partyId").asText()).isEqualTo(replayBody.get("partyId").asText());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM party_schema.party", Integer.class)).isEqualTo(1);

        HttpHeaders deniedHeaders = bearerHeaders("no-role-token", "denied-seed");
        deniedHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> denied = restTemplate.postForEntity(
                "/internal/v1/parties/retail-seeds",
                new HttpEntity<>(body, deniedHeaders),
                String.class);
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void runtimeRoleCanMutateOwnedPartyButCannotAccessFlywayOrOtherSchema() {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM party_schema.party", Integer.class)).isZero();
        UUID partyId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO party_schema.party
                    (party_id, party_type, status, display_name, version)
                VALUES (?, 'INDIVIDUAL', 'ACTIVE', 'Test', 0)
                """, partyId);
        assertThat(jdbcTemplate.update("""
                UPDATE party_schema.party
                SET display_name = 'Updated'
                WHERE party_id = ?
                """, partyId)).isEqualTo(1);
        assertThatThrownBy(() -> jdbcTemplate.queryForObject(
                "SELECT count(*) FROM party_schema.flyway_schema_history", Integer.class))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbcTemplate.queryForObject(
                "SELECT count(*) FROM other_service_schema.private_probe", Integer.class))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM party_schema.party", Integer.class)).isEqualTo(1);
    }

    private HttpHeaders bearerHeaders(String token, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.set("X-Correlation-Id", "test-correlation-" + UUID.randomUUID());
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        return headers;
    }

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private void insertParty(UUID partyId, String displayName) {
        jdbcTemplate.update("""
                INSERT INTO party_schema.party
                    (party_id, party_type, status, display_name, managing_branch_id, version)
                VALUES (?, 'INDIVIDUAL', 'ACTIVE', ?, NULL, 0)
                """, partyId, displayName);
    }

    private IdentityPrincipal identityPrincipal(UUID partyId, IdentityGrant... grants) {
        return new IdentityPrincipal(UUID.randomUUID(), partyId, List.of(grants));
    }

    private static Jwt jwtWithPartyGrant(
            String token, String subject, List<String> permissions,
            String grantPermission, UUID partyId) {
        Instant now = Instant.now();
        return Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(subject)
                .audience(List.of(AUDIENCE))
                .claim("party_permissions", permissions)
                .claim("party_grants", List.of(Map.of(
                        "permission", grantPermission,
                        "scopeType", "PARTY",
                        "scopeId", partyId.toString())))
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(300))
                .build();
    }

    private static Jwt jwtWithRole(String token, String subject, String role) {
        Instant now = Instant.now();
        return Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(subject)
                .audience(List.of(AUDIENCE))
                .claim("resource_access", java.util.Map.of(
                        "party-service", java.util.Map.of("roles", List.of(role))))
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(300))
                .build();
    }

    private static Jwt jwt(String token, String subject, List<String> permissions) {
        Instant now = Instant.now();
        return Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(subject)
                .audience(List.of(AUDIENCE))
                .claim("party_permissions", permissions)
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(300))
                .build();
    }

    @Test
    void branchLookupFiltersByBranchQueryAndTypeWithoutExposingSensitiveProfileData() throws Exception {
        UUID branchA = UUID.fromString("a8986a90-7d56-4e69-bf56-4819347adc49");
        UUID branchB = UUID.fromString("b8986a90-7d56-4e69-bf56-4819347adc49");
        UUID matchId = UUID.fromString("11111111-2222-4333-8444-555555555551");
        UUID wildcardId = UUID.fromString("11111111-2222-4333-8444-555555555552");
        UUID orgId = UUID.fromString("11111111-2222-4333-8444-555555555553");
        UUID otherBranchId = UUID.fromString("11111111-2222-4333-8444-555555555554");

        insertLookupParty(matchId, "INDIVIDUAL", "ACTIVE", "Nguyen Van An", branchA);
        insertLookupParty(wildcardId, "INDIVIDUAL", "ACTIVE", "Test 100% Customer", branchA);
        insertLookupParty(orgId, "ORGANIZATION", "ACTIVE", "Cong ty Nguyen", branchA);
        insertLookupParty(otherBranchId, "INDIVIDUAL", "ACTIVE", "Nguyen Branch B", branchB);
        jdbcTemplate.update("""
                INSERT INTO party_schema.individual_profile
                    (party_id, first_name, last_name, date_of_birth, national_id_hash)
                VALUES (?, 'An', 'Nguyen', DATE '1990-01-01', ?)
                """, matchId, "0123456789abcdef0123456789abcdef");

        when(jwtDecoder.decode("branch-lookup-token")).thenReturn(
                jwt("branch-lookup-token", "teller-subject", List.of()));
        when(identityPrincipalClient.currentPrincipal("branch-lookup-token")).thenReturn(
                new IdentityPrincipal(UUID.randomUUID(), null, List.of(
                        new IdentityGrant("party:lookup", "BRANCH", branchA.toString()))));

        ResponseEntity<String> found = restTemplate.exchange(
                "/v1/customers?branchId=" + branchA + "&q=nguyen&partyType=INDIVIDUAL&status=ACTIVE&limit=10",
                HttpMethod.GET, bearerEntity("branch-lookup-token"), String.class);
        assertThat(found.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(found.getBody());
        assertThat(json.get("total").asLong()).isEqualTo(1);
        assertThat(json.get("items").get(0).get("partyId").asText()).isEqualTo(matchId.toString());
        assertThat(found.getBody())
                .doesNotContain("national_id_hash")
                .doesNotContain("0123456789abcdef0123456789abcdef")
                .doesNotContain("1990-01-01")
                .doesNotContain("Nguyen Branch B");

        // Wildcard '%' must be escaped, not match all customers
        ResponseEntity<String> literalPercent = restTemplate.exchange(
                java.net.URI.create("/v1/customers?branchId=" + branchA + "&q=100%25"),
                HttpMethod.GET, bearerEntity("branch-lookup-token"), String.class);
        assertThat(literalPercent.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(literalPercent.getBody()).get("total").asLong()).isEqualTo(1);
        assertThat(objectMapper.readTree(literalPercent.getBody()).get("items").get(0).get("partyId").asText())
                .isEqualTo(wildcardId.toString());

        // Cross-branch lookup must fail 403
        ResponseEntity<String> forbidden = restTemplate.exchange(
                "/v1/customers?branchId=" + branchB,
                HttpMethod.GET, bearerEntity("branch-lookup-token"), String.class);
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Missing party:lookup grant (only SELF party:read) must fail 403
        when(jwtDecoder.decode("self-only-token")).thenReturn(
                jwt("self-only-token", "cust-subject", List.of()));
        when(identityPrincipalClient.currentPrincipal("self-only-token")).thenReturn(
                new IdentityPrincipal(UUID.randomUUID(), matchId, List.of(
                        new IdentityGrant("party:read", "SELF", matchId.toString()))));
        ResponseEntity<String> selfDenied = restTemplate.exchange(
                "/v1/customers?branchId=" + branchA,
                HttpMethod.GET, bearerEntity("self-only-token"), String.class);
        assertThat(selfDenied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void duplicatesEndpointFindsCaseInsensitiveSoftMatchesWithinAuthorizedBranch() throws Exception {
        UUID branchA = UUID.fromString("a8986a90-7d56-4e69-bf56-4819347adc49");
        UUID branchB = UUID.fromString("b8986a90-7d56-4e69-bf56-4819347adc49");
        UUID partyInA = UUID.randomUUID();
        UUID partyInB = UUID.randomUUID();
        insertLookupParty(partyInA, "INDIVIDUAL", "ACTIVE", "Nguyen Van Duplicate", branchA);
        insertLookupParty(partyInB, "INDIVIDUAL", "ACTIVE", "Nguyen Van Duplicate", branchB);

        when(jwtDecoder.decode("dup-teller")).thenReturn(jwt("dup-teller", "teller-dup", List.of()));
        when(identityPrincipalClient.currentPrincipal("dup-teller")).thenReturn(
                new IdentityPrincipal(UUID.randomUUID(), null, List.of(
                        new IdentityGrant("party:lookup", "BRANCH", branchA.toString()))));

        ResponseEntity<String> ok = restTemplate.exchange(
                "/v1/customers/duplicates?branchId=" + branchA
                        + "&partyType=INDIVIDUAL&displayName=nguyen van duplicate",
                HttpMethod.GET, bearerEntity("dup-teller"), String.class);
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode root = objectMapper.readTree(ok.getBody());
        assertThat(root.path("total").asInt()).isEqualTo(1);
        assertThat(root.path("items").get(0).path("partyId").asText()).isEqualTo(partyInA.toString());

        ResponseEntity<String> forbidden = restTemplate.exchange(
                "/v1/customers/duplicates?branchId=" + branchB
                        + "&partyType=INDIVIDUAL&displayName=Nguyen Van Duplicate",
                HttpMethod.GET, bearerEntity("dup-teller"), String.class);
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void branchLookupRejectsInvalidLimitAndHandlesIdentityUnavailable() throws Exception {
        UUID branchA = UUID.fromString("a8986a90-7d56-4e69-bf56-4819347adc49");
        when(jwtDecoder.decode("lookup-ok")).thenReturn(jwt("lookup-ok", "teller", List.of()));
        when(identityPrincipalClient.currentPrincipal("lookup-ok")).thenReturn(
                new IdentityPrincipal(UUID.randomUUID(), null, List.of(
                        new IdentityGrant("party:lookup", "BRANCH", branchA.toString()))));

        ResponseEntity<String> badLimit = restTemplate.exchange(
                "/v1/customers?branchId=" + branchA + "&limit=99",
                HttpMethod.GET, bearerEntity("lookup-ok"), String.class);
        assertThat(badLimit.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        when(jwtDecoder.decode("lookup-down")).thenReturn(jwt("lookup-down", "teller", List.of()));
        when(identityPrincipalClient.currentPrincipal("lookup-down"))
                .thenThrow(new IdentityServiceUnavailableException(new RuntimeException("down")));
        ResponseEntity<String> unavailable = restTemplate.exchange(
                "/v1/customers?branchId=" + branchA,
                HttpMethod.GET, bearerEntity("lookup-down"), String.class);
        assertThat(unavailable.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    private void insertLookupParty(
            UUID partyId, String partyType, String status, String displayName, UUID branchId) {
        jdbcTemplate.update("""
                INSERT INTO party_schema.party
                    (party_id, party_type, status, display_name, managing_branch_id, version)
                VALUES (?, ?, ?, ?, ?, 0)
                """, partyId, partyType, status, displayName, branchId);
    }

    private HttpEntity<Void> bearerEntity(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return new HttpEntity<>(headers);
    }
}
