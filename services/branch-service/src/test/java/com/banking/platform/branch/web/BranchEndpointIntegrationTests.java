package com.banking.platform.branch.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.banking.platform.branch.integration.IdentityGrant;
import com.banking.platform.branch.integration.IdentityPrincipal;
import com.banking.platform.branch.integration.IdentityPrincipalClient;
import com.banking.platform.branch.integration.IdentityServiceUnavailableException;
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

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BranchEndpointIntegrationTests {
    private static final String MIGRATOR = "branch_service_migrator";
    private static final String APP = "branch_service_app";
    private static final String MIGRATOR_PASSWORD = UUID.randomUUID().toString();
    private static final String APP_PASSWORD = UUID.randomUUID().toString();
    private static final String ISSUER = "https://idp.example/realms/banking";
    private static final String AUDIENCE = "branch-api";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17.12")
                    .withDatabaseName("branch_test")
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
        registry.add("branch.security.issuer-uri", () -> ISSUER);
        registry.add("branch.security.jwk-set-uri", () -> "https://idp.example/realms/banking/certs");
        registry.add("branch.security.audience", () -> AUDIENCE);
        registry.add("branch.identity.base-url", () -> "http://localhost:8080");
        registry.add("branch.identity.allow-http", () -> true);
    }

    @BeforeAll
    static void provisionDatabase() throws Exception {
        POSTGRES.execInContainer("psql", "-v", "ON_ERROR_STOP=1", "-U", "postgres",
                "-d", "branch_test", "-c",
                "CREATE ROLE " + MIGRATOR + " LOGIN PASSWORD '" + MIGRATOR_PASSWORD + "';"
                        + "CREATE ROLE " + APP + " LOGIN PASSWORD '" + APP_PASSWORD + "';"
                        + "CREATE SCHEMA branch_schema AUTHORIZATION " + MIGRATOR + ";"
                        + "REVOKE ALL ON SCHEMA branch_schema FROM PUBLIC;"
                        + "GRANT USAGE ON SCHEMA branch_schema TO " + APP + ";");
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD)
                .schemas("branch_schema")
                .defaultSchema("branch_schema")
                .createSchemas(false)
                .locations("classpath:db/migration")
                .load()
                .migrate();
        try (Connection connection = adminConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA other_service_schema AUTHORIZATION postgres");
            statement.execute("CREATE TABLE other_service_schema.private_probe (id UUID PRIMARY KEY)");
        }
    }

    @BeforeEach
    void resetDatabaseAndConfigureTokens() {
        try (Connection connection = migratorConnection(); var statement = connection.createStatement()) {
            statement.execute("TRUNCATE TABLE branch_schema.branch_audit, branch_schema.branch");
        } catch (Exception exception) {
            throw new IllegalStateException("Could not reset Branch test data", exception);
        }
        when(jwtDecoder.decode("admin-token")).thenReturn(adminJwt());
        when(jwtDecoder.decode("reader-token"))
                .thenReturn(jwt("reader-token", "reader-subject", List.of("branch:read"), List.of()));
        when(jwtDecoder.decode("no-branch-access"))
                .thenReturn(jwt("no-branch-access", "no-access", List.of(), List.of()));
        when(jwtDecoder.decode("legacy-admin-token"))
                .thenReturn(jwt("legacy-admin-token", "legacy-admin", List.of("branch:admin"), List.of()));
        when(identityPrincipalClient.currentPrincipal("no-branch-access"))
                .thenReturn(principal());
        when(identityPrincipalClient.currentPrincipal("legacy-admin-token"))
                .thenReturn(principal());
    }

    @Test
    void requiresAuthenticationAndBranchAdministrationForCreation() {
        ResponseEntity<String> anonymous = restTemplate.postForEntity(
                "/v1/branches", createBody("HCM-01", "Ho Chi Minh"), String.class);
        assertThat(anonymous.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> forbidden = post("reader-token", "HCM-01", "Ho Chi Minh");
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> legacyAdmin = post("legacy-admin-token", "HCM-01", "Ho Chi Minh");
        assertThat(legacyAdmin.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void createsBranchAndListsWithStatusFilterAndPageBounds() throws Exception {
        ResponseEntity<String> created = post("admin-token", " hcm-01 ", " Ho Chi Minh ");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode branch = objectMapper.readTree(created.getBody());
        assertThat(branch.get("code").asText()).isEqualTo("HCM-01");
        assertThat(branch.get("name").asText()).isEqualTo("Ho Chi Minh");
        assertThat(branch.get("status").asText()).isEqualTo("ACTIVE");
        UUID branchId = UUID.fromString(branch.get("branchId").asText());
        when(identityPrincipalClient.currentPrincipal("admin-token")).thenReturn(principal(
                new IdentityGrant("branch:read", "BRANCH", branchId.toString())));
        assertThat(created.getHeaders().getFirst("X-Correlation-Id")).isNotBlank();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM branch_schema.branch_audit", Integer.class)).isEqualTo(1);

        ResponseEntity<String> page = restTemplate.exchange(
                "/v1/branches?status=ACTIVE&page=0&size=10",
                HttpMethod.GET, new HttpEntity<>(headers("admin-token")), String.class);
        assertThat(page.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode result = objectMapper.readTree(page.getBody());
        assertThat(result.get("items")).hasSize(1);
        assertThat(result.get("totalElements").asLong()).isEqualTo(1);

        ResponseEntity<String> invalidPage = restTemplate.exchange(
                "/v1/branches?page=-1&size=10",
                HttpMethod.GET, new HttpEntity<>(headers("admin-token")), String.class);
        assertThat(invalidPage.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        ResponseEntity<String> invalidStatus = restTemplate.exchange(
                "/v1/branches?status=UNKNOWN",
                HttpMethod.GET, new HttpEntity<>(headers("admin-token")), String.class);
        assertThat(invalidStatus.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void createsBranchWithoutCallerCorrelationIdAndAuditsGeneratedId() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("admin-token");
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<String> created = restTemplate.postForEntity(
                "/v1/branches",
                new HttpEntity<>(createBody("HCM-02", "Ho Chi Minh"), headers),
                String.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String correlationId = created.getHeaders().getFirst("X-Correlation-Id");
        assertThat(correlationId).isNotBlank();
        String resourceId = objectMapper.readTree(created.getBody()).get("branchId").asText();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT correlation_id FROM branch_schema.branch_audit WHERE resource_id = ?",
                String.class, resourceId)).isEqualTo(correlationId);
    }

    @Test
    void codeIsUniqueWithoutCaseSensitivityAndScopedReadHidesOtherBranches() throws Exception {
        ResponseEntity<String> first = post("admin-token", "HN-01", "Ha Noi");
        ResponseEntity<String> duplicate = post("admin-token", "hn-01", "Another Name");
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(objectMapper.readTree(duplicate.getBody()).get("code").asText())
                .isEqualTo("BRANCH.CODE_EXISTS");
        UUID branchId = UUID.fromString(objectMapper.readTree(first.getBody()).get("branchId").asText());
        when(jwtDecoder.decode("scoped-token")).thenReturn(jwt(
                "scoped-token", "scoped-subject", List.of(), List.of(Map.of(
                        "permission", "branch:read",
                        "scopeType", "BRANCH",
                        "scopeId", branchId.toString()))));
        when(identityPrincipalClient.currentPrincipal("scoped-token")).thenReturn(principal(
                new IdentityGrant("branch:read", "BRANCH", branchId.toString())));
        when(identityPrincipalClient.currentPrincipal("no-branch-access")).thenReturn(principal());

        ResponseEntity<String> scopedGet = restTemplate.exchange(
                "/v1/branches/" + branchId, HttpMethod.GET,
                new HttpEntity<>(headers("scoped-token")), String.class);
        assertThat(scopedGet.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> hiddenGet = restTemplate.exchange(
                "/v1/branches/" + branchId, HttpMethod.GET,
                new HttpEntity<>(headers("no-branch-access")), String.class);
        assertThat(hiddenGet.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<String> scopedList = restTemplate.exchange(
                "/v1/branches?page=0&size=10", HttpMethod.GET,
                new HttpEntity<>(headers("scoped-token")), String.class);
        assertThat(scopedList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(scopedList.getBody()).get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void branchReadFailsClosedWhenIdentityServiceIsUnavailable() throws Exception {
        ResponseEntity<String> created = post("admin-token", "HCM-03", "Ho Chi Minh");
        UUID branchId = UUID.fromString(objectMapper.readTree(created.getBody()).get("branchId").asText());
        when(identityPrincipalClient.currentPrincipal("admin-token"))
                .thenThrow(new IdentityServiceUnavailableException());

        ResponseEntity<String> response = restTemplate.exchange(
                "/v1/branches/" + branchId, HttpMethod.GET,
                new HttpEntity<>(headers("admin-token")), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(objectMapper.readTree(response.getBody()).get("code").asText())
                .isEqualTo("AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE");
        assertThat(objectMapper.readTree(response.getBody()).get("retryable").asBoolean()).isTrue();
    }

    @Test
    void internalReferenceRequiresDedicatedClientRoleAndReturnsMinimalFields() throws Exception {
        ResponseEntity<String> created = post("admin-token", "HCM-04", "Ho Chi Minh");
        UUID branchId = UUID.fromString(
                objectMapper.readTree(created.getBody()).get("branchId").asText());
        when(jwtDecoder.decode("branch-reference-token")).thenReturn(
                jwtWithClientRoles("branch-reference-token", "branch-reference-subject",
                        List.of("branch-reference-reader")));
        when(jwtDecoder.decode("no-branch-reference-role")).thenReturn(
                jwtWithClientRoles("no-branch-reference-role", "no-role-subject", List.of()));

        ResponseEntity<String> denied = restTemplate.exchange(
                "/internal/v1/branches/" + branchId + "/reference", HttpMethod.GET,
                new HttpEntity<>(headers("no-branch-reference-role")), String.class);
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> allowed = restTemplate.exchange(
                "/internal/v1/branches/" + branchId + "/reference", HttpMethod.GET,
                new HttpEntity<>(headers("branch-reference-token")), String.class);
        assertThat(allowed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(allowed.getBody())
                .contains(branchId.toString())
                .contains("\"status\":\"ACTIVE\"")
                .doesNotContain("\"name\"")
                .doesNotContain("\"code\"");
    }

    @Test
    void runtimeRoleCanReadOwnedDataButCannotAccessMigrationOrOtherSchemas() {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM branch_schema.branch", Integer.class)).isZero();
        assertThatThrownBy(() -> jdbcTemplate.queryForObject(
                "SELECT count(*) FROM branch_schema.flyway_schema_history", Integer.class))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbcTemplate.queryForObject(
                "SELECT count(*) FROM other_service_schema.private_probe", Integer.class))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    private ResponseEntity<String> post(String token, String code, String name) {
        HttpHeaders headers = headers(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.postForEntity(
                "/v1/branches", new HttpEntity<>(createBody(code, name), headers), String.class);
    }

    private String createBody(String code, String name) {
        return "{\"code\":\"" + code + "\",\"name\":\"" + name + "\"}";
    }

    private HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.set("X-Correlation-Id", "branch-test-" + UUID.randomUUID());
        return headers;
    }

    private static Jwt jwt(String token, String subject, List<String> permissions,
                           List<Map<String, String>> grants) {
        Instant now = Instant.now();
        return Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(subject)
                .audience(List.of(AUDIENCE))
                .claim("branch_permissions", permissions)
                .claim("branch_grants", grants)
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(300))
                .build();
    }

    private static Jwt jwtWithClientRoles(String token, String subject, List<String> roles) {
        Instant now = Instant.now();
        return Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(subject)
                .audience(List.of(AUDIENCE))
                .claim("resource_access", Map.of(
                        "branch-service", Map.of("roles", roles)))
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(300))
                .build();
    }

    private static Jwt adminJwt() {
        Instant now = Instant.now();
        return Jwt.withTokenValue("admin-token")
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject("admin-subject")
                .audience(List.of(AUDIENCE))
                .claim("branch_permissions", List.of("branch:admin", "branch:read"))
                .claim("resource_access", Map.of(
                        "branch-service",
                        Map.of("roles", List.of("branch-catalog-admin"))))
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(300))
                .build();
    }

    private static IdentityPrincipal principal(IdentityGrant... grants) {
        return new IdentityPrincipal(UUID.randomUUID(), List.of(grants));
    }

    private static Connection adminConnection() throws Exception {
        return DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static Connection migratorConnection() throws Exception {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD);
    }
}
