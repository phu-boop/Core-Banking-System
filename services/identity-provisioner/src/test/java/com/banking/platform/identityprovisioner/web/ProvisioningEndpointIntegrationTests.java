package com.banking.platform.identityprovisioner.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.identityprovisioner.application.port.out.AccountSeedClient;
import com.banking.platform.identityprovisioner.application.port.out.KeycloakAdminClient;
import com.banking.platform.identityprovisioner.application.port.out.PartySeedClient;
import com.banking.platform.identityprovisioner.integration.SeedIntegrationException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ProvisioningEndpointIntegrationTests {
    private static final String MIGRATOR = "identity_service_migrator";
    private static final String APP = "identity_service_app";
    private static final String PROVISIONER = "identity_service_provisioner";
    private static final String ISSUER = "https://idp.example/realms/banking";
    private static final String AUDIENCE = "identity-provisioner";
    private static final String ADMIN_PASSWORD = "test-admin-password";
    private static final String MIGRATOR_PASSWORD = UUID.randomUUID().toString();
    private static final String APP_PASSWORD = UUID.randomUUID().toString();
    private static final String PROVISIONER_PASSWORD = UUID.randomUUID().toString();
    private static final UUID OPERATOR_ID =
            UUID.fromString("6d08a936-b0a2-4feb-aec6-e438b1c861e0");
    private static final UUID APPROVER_ID =
            UUID.fromString("5b15ff12-3cc3-4114-a776-6fd61a50ec54");
    private static final UUID TARGET_ID =
            UUID.fromString("8ca8ba25-46ee-44f4-9a7e-c88ed8cffcd7");
    private static final UUID DISABLED_OPERATOR_ID =
            UUID.fromString("fe8a197a-92e1-4c79-8c76-7251061f80eb");
    private static final UUID PARTY_ID =
            UUID.fromString("a0af8908-2381-47a4-b18f-f01cfe21c968");
    private static final UUID RETAIL_ROLE_VERSION =
            UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID RETAIL_BRANCH_ROLE_VERSION =
            UUID.fromString("10000000-0000-4000-8000-00000000000c");
    private static final UUID KEYCLOAK_SEED_USER_ID =
            UUID.fromString("7b3b0eb6-27d7-4a0d-9e01-3c176f75e33c");
    private static final String RETAIL_ISSUER = "http://localhost:8180/realms/core-banking";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17.12")
                    .withDatabaseName("provisioner_test")
                    .withUsername("postgres")
                    .withPassword(ADMIN_PASSWORD)
                    .withEnv("IDENTITY_SERVICE_MIGRATOR_PASSWORD", MIGRATOR_PASSWORD)
                    .withEnv("IDENTITY_SERVICE_APP_PASSWORD", APP_PASSWORD)
                    .withEnv("IDENTITY_SERVICE_PROVISIONER_PASSWORD", PROVISIONER_PASSWORD);

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private PartySeedClient partySeedClient;

    @MockitoBean
    private AccountSeedClient accountSeedClient;

    @MockitoBean
    private KeycloakAdminClient keycloakAdminClient;

    private final AtomicBoolean seedUserEnabled = new AtomicBoolean();
    private final AtomicBoolean seedPasswordUpdateRequired = new AtomicBoolean(true);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> PROVISIONER);
        registry.add("spring.datasource.password", () -> PROVISIONER_PASSWORD);
        registry.add("provisioner.security.issuer-uri", () -> ISSUER);
        registry.add("provisioner.security.jwk-set-uri",
                () -> "https://idp.example/realms/banking/certs");
        registry.add("provisioner.security.audience", () -> AUDIENCE);
        registry.add("provisioner.security.cli-client-id", () -> "identity-provisioner-cli");
        registry.add("provisioner.retail-seed.enabled", () -> true);
        registry.add("provisioner.retail-seed.target-environment", () -> "local");
        registry.add("provisioner.retail-seed.realm", () -> "core-banking");
        registry.add("provisioner.retail-seed.issuer-uri", () -> RETAIL_ISSUER);
        registry.add("provisioner.retail-seed.party-service-url", () -> "http://localhost:8081");
        registry.add("provisioner.retail-seed.account-service-url", () -> "http://localhost:8085");
        registry.add("provisioner.retail-seed.keycloak-admin-url", () -> "http://localhost:8180");
        registry.add("provisioner.retail-seed.temporary-password", () -> "local-seed-password-123");
        registry.add("provisioner.retail-seed.party-client-id", () -> "party-seeder");
        registry.add("provisioner.retail-seed.party-client-secret", () -> "party-seeder-secret-123");
        registry.add("provisioner.retail-seed.account-client-id", () -> "account-seeder");
        registry.add("provisioner.retail-seed.account-client-secret", () -> "account-seeder-secret-123");
        registry.add("provisioner.retail-seed.keycloak-admin-client-id", () -> "keycloak-seeder");
        registry.add("provisioner.retail-seed.keycloak-admin-client-secret",
                () -> "keycloak-seeder-secret-123");
        // Disable scheduled publisher/reaper in integration tests to avoid fork hangs after Testcontainers teardown.
        registry.add("provisioner.registration-otp.kafka.enabled", () -> "false");
        registry.add("provisioner.self-registration.reaper-enabled", () -> "false");
    }

    @Test
    void preparesRetailSeedResumesApprovalAndEnablesOnlyAfterPasswordAndRoleChecks() throws Exception {
        String body = """
                {"reason":"Prepare local UI customer","ticketReference":"LOCAL-SEED-1001"}
                """;
        ResponseEntity<String> prepared = post(
                "/internal/v1/retail-seeds/prepare", "operator-token", body, "retail-seed-1001");
        assertThat(prepared.getStatusCode())
                .withFailMessage("Retail seed prepare response: %s", prepared.getBody())
                .isEqualTo(HttpStatus.CREATED);
        String runId = jsonField(prepared, "runId");
        String userId = jsonField(prepared, "identityUserId");
        String requestId = jsonField(prepared, "roleRequestId");
        String payloadHash = jsonField(prepared, "rolePayloadHash");
        assertThat(jsonField(prepared, "status")).isEqualTo("PENDING_ROLE_ASSIGNMENT");
        assertThat(jsonField(prepared, "accountId")).isEqualTo("d6694f5c-19d1-47d7-87d1-97840aedcba6");

        ResponseEntity<String> replay = post(
                "/internal/v1/retail-seeds/prepare", "operator-token", body, "retail-seed-1001");
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(jsonField(replay, "runId")).isEqualTo(runId);
        assertThat(count("identity_schema.retail_seed_run")).isEqualTo(1);
        assertThat(count("identity_schema.provisioning_request")).isEqualTo(1);

        ResponseEntity<String> conflict = post(
                "/internal/v1/retail-seeds/prepare",
                "operator-token",
                body.replace("Prepare local UI customer", "Different payload"),
                "retail-seed-1001");
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<String> earlyComplete = post(
                "/internal/v1/retail-seeds/" + runId + "/complete",
                "operator-token", "{}", null);
        assertThat(earlyComplete.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ResponseEntity<String> earlySecondaryAccount = post(
                "/internal/v1/retail-seeds/" + runId + "/secondary-account",
                "operator-token", "{}", null);
        assertThat(earlySecondaryAccount.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(seedUserEnabled.get()).isFalse();

        assertThat(post("/internal/v1/provisioning/requests/" + requestId + "/approve",
                "approver-token", hashBody(payloadHash), null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(post("/internal/v1/provisioning/requests/" + requestId + "/apply",
                "operator-token", hashBody(payloadHash), null).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<String> completed = post(
                "/internal/v1/retail-seeds/" + runId + "/complete",
                "operator-token", "{}", null);
        assertThat(completed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jsonField(completed, "status")).isEqualTo("COMPLETED");
        assertThat(seedUserEnabled.get()).isTrue();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.user_identity
                WHERE user_id = ? AND issuer = ? AND subject = ? AND party_id = ? AND status = 'ACTIVE'
                """, Integer.class, UUID.fromString(userId), RETAIL_ISSUER,
                KEYCLOAK_SEED_USER_ID.toString(), PARTY_ID)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.role_assignment
                WHERE user_id = ? AND role_version_id = ? AND scope_type = 'SELF'
                  AND scope_id = ? AND status = 'ACTIVE'
                """, Integer.class, UUID.fromString(userId), RETAIL_ROLE_VERSION,
                PARTY_ID.toString())).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.provisioning_audit
                WHERE action = 'RETAIL_SEED:COMPLETE' AND result = 'SUCCESS'
                """, Integer.class)).isEqualTo(1);

        String secondaryIdempotencyKey = "retail-seed:" + runId + ":secondary-account";
        AccountSeedClient.AccountSeedResult secondaryAccount =
                new AccountSeedClient.AccountSeedResult(
                        UUID.fromString("8aa2afce-1836-4792-97ae-f7ff29524f36"),
                        PARTY_ID, "DEMO-ACC-CUST-002", "PAYMENT", "VND", "ACTIVE",
                        OffsetDateTime.parse("2026-12-07T04:29:23.102+07:00"),
                        OffsetDateTime.parse("2026-12-07T04:29:23.102+07:00"));
        seedPasswordUpdateRequired.set(false);
        when(accountSeedClient.ensureSecondaryAccount(
                eq(PARTY_ID), eq(secondaryIdempotencyKey), anyString()))
                .thenReturn(secondaryAccount);
        String secondaryPath = "/internal/v1/retail-seeds/" + runId + "/secondary-account";
        ResponseEntity<String> secondaryCreated =
                post(secondaryPath, "operator-token", "{}", null);
        ResponseEntity<String> secondaryReplay =
                post(secondaryPath, "operator-token", "{}", null);
        assertThat(secondaryCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(jsonField(secondaryCreated, "accountNumber")).isEqualTo("DEMO-ACC-CUST-002");
        assertThat(jsonField(secondaryCreated, "partyId")).isEqualTo(PARTY_ID.toString());
        assertThat(jsonField(secondaryReplay, "accountId"))
                .isEqualTo(jsonField(secondaryCreated, "accountId"));
        verify(accountSeedClient, times(2))
                .ensureSecondaryAccount(eq(PARTY_ID), eq(secondaryIdempotencyKey), anyString());
        verify(partySeedClient, atLeast(2)).inspectParty(eq(PARTY_ID), anyString());
        verify(partySeedClient, times(1)).ensureParty(anyString(), anyString());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.provisioning_audit
                WHERE action = 'RETAIL_SEED:SECONDARY_ACCOUNT' AND result = 'SUCCESS'
                """, Integer.class)).isEqualTo(2);
        assertThatThrownBy(() -> executeAs(PROVISIONER, PROVISIONER_PASSWORD,
                "UPDATE identity_schema.retail_seed_run SET reason = 'mutated' WHERE run_id = '"
                        + runId + "'"))
                .isInstanceOf(java.sql.SQLException.class)
                .hasMessageContaining("Retail seed request fields are immutable");
    }

    @Test
    void resumesPartialPartyFailureWithTheSameKeyWithoutDuplicatingTheRun() {
        when(partySeedClient.ensureParty(anyString(), anyString()))
                .thenThrow(new SeedIntegrationException("PARTY_SERVICE_UNAVAILABLE", false))
                .thenReturn(new PartySeedClient.PartySeedResult(PARTY_ID, "INDIVIDUAL", "ACTIVE"));
        String body = """
                {"reason":"Recover local UI seed","ticketReference":"LOCAL-SEED-1002"}
                """;

        ResponseEntity<String> failed = post(
                "/internal/v1/retail-seeds/prepare", "operator-token", body, "retail-seed-1002");
        assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(failed.getBody()).contains("PARTY_SERVICE_UNAVAILABLE");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.retail_seed_run WHERE idempotency_key = ?
                """, String.class, "retail-seed-1002")).isEqualTo("PARTIAL");

        ResponseEntity<String> resumed = post(
                "/internal/v1/retail-seeds/prepare", "operator-token", body, "retail-seed-1002");
        assertThat(resumed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(jsonField(resumed, "status")).isEqualTo("PENDING_ROLE_ASSIGNMENT");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.retail_seed_run WHERE idempotency_key = ?
                """, Integer.class, "retail-seed-1002")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT identity_user_id FROM identity_schema.retail_seed_run
                WHERE idempotency_key = ?
                """, UUID.class, "retail-seed-1002"))
                .isEqualTo(UUID.fromString(jsonField(resumed, "identityUserId")));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.provisioning_audit
                WHERE action = 'RETAIL_SEED:PARTIAL' AND result = 'PARTIAL'
                """, Integer.class)).isEqualTo(1);
        verify(partySeedClient, times(2)).ensureParty(anyString(), anyString());
    }

    @Test
    void resumesPartialAccountFailureWithTheSameKeyWithoutDuplicatingTheRun() {
        when(accountSeedClient.ensureAccount(eq(PARTY_ID), anyString(), anyString()))
                .thenThrow(new SeedIntegrationException("ACCOUNT_SERVICE_UNAVAILABLE", false))
                .thenReturn(new AccountSeedClient.AccountSeedResult(
                        UUID.fromString("d6694f5c-19d1-47d7-87d1-97840aedcba6"),
                        PARTY_ID, "DEMO-ACC-CUST-001", "PAYMENT", "VND", "ACTIVE",
                        OffsetDateTime.parse("2026-12-07T04:29:23.102+07:00"),
                        OffsetDateTime.parse("2026-12-07T04:29:23.102+07:00")));
        String body = """
                {"reason":"Recover account response parsing","ticketReference":"LOCAL-SEED-1003"}
                """;

        ResponseEntity<String> failed = post(
                "/internal/v1/retail-seeds/prepare", "operator-token", body, "retail-seed-1003");
        assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(failed.getBody()).contains("ACCOUNT_SERVICE_UNAVAILABLE");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.retail_seed_run WHERE idempotency_key = ?
                """, String.class, "retail-seed-1003")).isEqualTo("PARTIAL");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.retail_seed_run
                WHERE idempotency_key = ? AND account_id IS NULL
                """, Integer.class, "retail-seed-1003")).isEqualTo(1);

        ResponseEntity<String> resumed = post(
                "/internal/v1/retail-seeds/prepare", "operator-token", body, "retail-seed-1003");
        assertThat(resumed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(jsonField(resumed, "status")).isEqualTo("PENDING_ROLE_ASSIGNMENT");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.retail_seed_run WHERE idempotency_key = ?
                """, Integer.class, "retail-seed-1003")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT account_id FROM identity_schema.retail_seed_run WHERE idempotency_key = ?
                """, UUID.class, "retail-seed-1003"))
                .isEqualTo(UUID.fromString(jsonField(resumed, "accountId")));

        ArgumentCaptor<String> idempotencyKeys = ArgumentCaptor.forClass(String.class);
        verify(accountSeedClient, times(2))
                .ensureAccount(eq(PARTY_ID), idempotencyKeys.capture(), anyString());
        List<String> capturedKeys = idempotencyKeys.getAllValues();
        assertThat(capturedKeys).hasSize(2);
        assertThat(capturedKeys.getFirst()).isEqualTo(capturedKeys.get(1))
                .startsWith("retail-seed:").endsWith(":account");
    }

    @org.junit.jupiter.api.BeforeAll
    static void provisionDatabase() throws Exception {
        String identityServiceDirectory = System.getProperty("identity.service.basedir");
        Path bootstrapPath = Path.of(
                identityServiceDirectory, "database", "bootstrap", "identity-service-ownership.sql");
        POSTGRES.copyFileToContainer(
                MountableFile.forHostPath(bootstrapPath.toString()),
                "/tmp/identity-service-ownership.sql");
        var bootstrapResult = POSTGRES.execInContainer(
                "psql", "-v", "ON_ERROR_STOP=1",
                "--username", POSTGRES.getUsername(),
                "--dbname", POSTGRES.getDatabaseName(),
                "-f", "/tmp/identity-service-ownership.sql");
        assertThat(bootstrapResult.getExitCode())
                .withFailMessage("Identity ownership bootstrap failed: %s", bootstrapResult.getStderr())
                .isZero();

        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD)
                .schemas("identity_schema")
                .defaultSchema("identity_schema")
                .createSchemas(false)
                .locations("filesystem:" + identityServiceDirectory + "/src/main/resources/db/migration")
                .target("4")
                .load()
                .migrate();
        assertThat(currentFlywayVersion()).isEqualTo("4");

        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD)
                .schemas("identity_schema")
                .defaultSchema("identity_schema")
                .createSchemas(false)
                .locations("filesystem:" + identityServiceDirectory + "/src/main/resources/db/migration")
                .load()
                .migrate();
        assertThat(currentFlywayVersion()).isEqualTo("25");

        try (Connection connection = migratorConnection();
                var insert = connection.prepareStatement("""
                        INSERT INTO identity_schema.user_identity
                            (user_id, issuer, subject, party_id, status)
                        VALUES (?, ?, ?, ?, 'ACTIVE')
                        """)) {
            addMapping(insert, OPERATOR_ID, "operator-subject", null);
            addMapping(insert, APPROVER_ID, "approver-subject", null);
            addMapping(insert, TARGET_ID, "target-subject", PARTY_ID);
        }
        try (Connection connection = migratorConnection();
                var insert = connection.prepareStatement("""
                        INSERT INTO identity_schema.user_identity
                            (user_id, issuer, subject, status)
                        VALUES (?, ?, ?, 'DISABLED')
                        """)) {
            insert.setObject(1, DISABLED_OPERATOR_ID);
            insert.setString(2, ISSUER);
            insert.setString(3, "disabled-operator-subject");
            insert.executeUpdate();
        }
    }

    @BeforeEach
    void resetStateAndConfigureTokens() throws Exception {
        seedUserEnabled.set(false);
        seedPasswordUpdateRequired.set(true);
        when(partySeedClient.ensureParty(anyString(), anyString()))
                .thenReturn(new PartySeedClient.PartySeedResult(PARTY_ID, "INDIVIDUAL", "ACTIVE"));
        when(partySeedClient.inspectParty(eq(PARTY_ID), anyString()))
                .thenReturn(new PartySeedClient.PartySeedResult(PARTY_ID, "INDIVIDUAL", "ACTIVE"));
        when(accountSeedClient.ensureAccount(eq(PARTY_ID), anyString(), anyString()))
                .thenReturn(new AccountSeedClient.AccountSeedResult(
                        UUID.fromString("d6694f5c-19d1-47d7-87d1-97840aedcba6"),
                        PARTY_ID, "DEMO-ACC-CUST-001", "PAYMENT", "VND", "ACTIVE",
                        OffsetDateTime.parse("2026-12-07T04:29:23.102+07:00"),
                        OffsetDateTime.parse("2026-12-07T04:29:23.102+07:00")));
        when(keycloakAdminClient.ensureDisabledUser(PARTY_ID))
                .thenReturn(new KeycloakAdminClient.KeycloakSeedUser(
                        KEYCLOAK_SEED_USER_ID, "demo-customer-01",
                        "demo-customer-01@example.test", false, true,
                        PARTY_ID, "DEMO-CUST-001"));
        when(keycloakAdminClient.inspectUser(any(UUID.class))).thenAnswer(invocation ->
                new KeycloakAdminClient.KeycloakSeedUser(
                        KEYCLOAK_SEED_USER_ID, "demo-customer-01",
                        "demo-customer-01@example.test", seedUserEnabled.get(),
                        seedPasswordUpdateRequired.get(), PARTY_ID, "DEMO-CUST-001"));
        doAnswer(invocation -> {
            seedUserEnabled.set(true);
            return null;
        }).when(keycloakAdminClient).enableUser(any(UUID.class));
        try (Connection connection = migratorConnection();
                var statement = connection.createStatement()) {
            statement.execute("""
                    TRUNCATE TABLE
                        identity_schema.provisioning_audit,
                        identity_schema.retail_seed_run,
                        identity_schema.provisioning_step,
                        identity_schema.provisioning_operation,
                        identity_schema.provisioning_approval,
                        identity_schema.provisioning_request,
                        identity_schema.role_assignment
                    """);
        }
        try (Connection connection = migratorConnection();
                var delete = connection.prepareStatement("""
                        DELETE FROM identity_schema.user_identity
                        WHERE issuer = ? AND subject = ?
                        """)) {
            delete.setString(1, RETAIL_ISSUER);
            delete.setString(2, KEYCLOAK_SEED_USER_ID.toString());
            delete.executeUpdate();
        }
        when(jwtDecoder.decode("operator-token"))
                .thenReturn(jwt("operator-token", "operator-subject", List.of("operator")));
        when(jwtDecoder.decode("approver-token"))
                .thenReturn(jwt("approver-token", "approver-subject", List.of("approver")));
        when(jwtDecoder.decode("same-actor-approver-token"))
                .thenReturn(jwt("same-actor-approver-token", "operator-subject", List.of("approver")));
        when(jwtDecoder.decode("wrong-role-token"))
                .thenReturn(jwt("wrong-role-token", "operator-subject", List.of("viewer")));
        when(jwtDecoder.decode("unmapped-operator-token"))
                .thenReturn(jwt("unmapped-operator-token", "unmapped-subject", List.of("operator")));
        when(jwtDecoder.decode("disabled-operator-token"))
                .thenReturn(jwt("disabled-operator-token", "disabled-operator-subject", List.of("operator")));
    }

    @Test
    void supportsDryRunThenIdempotentTwoPersonAssignmentAndReplay() throws Exception {
        String command = assignRoleCommand("Approved access", "CHG-1001");
        ResponseEntity<String> preview = post(
                "/internal/v1/provisioning/dry-runs", "operator-token", command, null);
        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(preview.getBody())
                .contains("\"secondApprovalRequired\":true")
                .contains("\"roleCode\":\"RETAIL_CUSTOMER\"");
        assertThat(count("identity_schema.provisioning_request")).isZero();
        assertThat(count("identity_schema.provisioning_audit")).isZero();

        ResponseEntity<String> submitted = post(
                "/internal/v1/provisioning/requests", "operator-token", command, "assign-1001");
        assertThat(submitted.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = jsonField(submitted, "requestId");
        String payloadHash = jsonField(submitted, "payloadHash");
        assertThat(jsonField(submitted, "status")).isEqualTo("PENDING_APPROVAL");

        ResponseEntity<String> replay = post(
                "/internal/v1/provisioning/requests", "operator-token", command, "assign-1001");
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(jsonField(replay, "requestId")).isEqualTo(requestId);
        assertThat(count("identity_schema.provisioning_request")).isEqualTo(1);
        assertThat(count("identity_schema.provisioning_audit")).isEqualTo(1);

        ResponseEntity<String> conflict = post(
                "/internal/v1/provisioning/requests",
                "operator-token",
                assignRoleCommand("Changed reason", "CHG-1001"),
                "assign-1001");
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<String> applyBeforeApproval = post(
                "/internal/v1/provisioning/requests/" + requestId + "/apply",
                "operator-token", hashBody(payloadHash), null);
        assertThat(applyBeforeApproval.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<String> selfApproval = post(
                "/internal/v1/provisioning/requests/" + requestId + "/approve",
                "same-actor-approver-token", hashBody(payloadHash), null);
        assertThat(selfApproval.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> badHash = post(
                "/internal/v1/provisioning/requests/" + requestId + "/approve",
                "approver-token", hashBody("0".repeat(64)), null);
        assertThat(badHash.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<String> approved = post(
                "/internal/v1/provisioning/requests/" + requestId + "/approve",
                "approver-token", hashBody(payloadHash), null);
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jsonField(approved, "status")).isEqualTo("APPROVED");

        ResponseEntity<String> applied = post(
                "/internal/v1/provisioning/requests/" + requestId + "/apply",
                "operator-token", hashBody(payloadHash), null);
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jsonField(applied, "status")).isEqualTo("COMPLETED");

        ResponseEntity<String> applyReplay = post(
                "/internal/v1/provisioning/requests/" + requestId + "/apply",
                "operator-token", hashBody(payloadHash), null);
        assertThat(applyReplay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(count("identity_schema.role_assignment")).isEqualTo(1);
        assertThat(count("identity_schema.provisioning_operation")).isEqualTo(1);
        assertThat(count("identity_schema.provisioning_audit")).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.role_assignment
                WHERE user_id = ? AND role_version_id = ? AND scope_type = 'SELF'
                  AND scope_id = ? AND status = 'ACTIVE'
                """, Integer.class, TARGET_ID, RETAIL_ROLE_VERSION, PARTY_ID.toString())).isEqualTo(1);
    }

    @Test
    void rejectsMissingRoleInactiveActorsUnsupportedScopesAndUnpublishedVersions() {
        String command = assignRoleCommand("Approved access", "CHG-2001");
        assertThat(post("/internal/v1/provisioning/dry-runs", "wrong-role-token", command, null)
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post("/internal/v1/provisioning/dry-runs", "unmapped-operator-token", command, null)
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post("/internal/v1/provisioning/dry-runs", "disabled-operator-token", command, null)
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        String unsupportedScope = command.replace("\"scopeType\":\"SELF\"", "\"scopeType\":\"GLOBAL\"");
        assertThat(post("/internal/v1/provisioning/dry-runs", "operator-token", unsupportedScope, null)
                .getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        String draftRole = command.replace(RETAIL_ROLE_VERSION.toString(),
                "10000000-0000-4000-8000-000000000002");
        assertThat(post("/internal/v1/provisioning/dry-runs", "operator-token", draftRole, null)
                .getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        String invalidAccountScope = command
                .replace("\"scopeType\":\"SELF\"", "\"scopeType\":\"ACCOUNT\"")
                .replace(PARTY_ID.toString(), "not-a-uuid");
        assertThat(post("/internal/v1/provisioning/dry-runs", "operator-token",
                invalidAccountScope, null).getStatusCode())
                .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(post("/internal/v1/retail-seeds/prepare", "wrong-role-token",
                "{\"reason\":\"blocked\",\"ticketReference\":\"CHG-2001\"}",
                "retail-seed-forbidden").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void assignsAccountAndBranchScopedGrantsOnlyAfterApproval() {
        UUID accountId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        String accountCommand = scopedRoleCommand(
                "Grant access to owned transfer account", "CHG-2301",
                RETAIL_ROLE_VERSION, "ACCOUNT", accountId);
        String branchCommand = scopedRoleCommand(
                "Grant access to processing branch", "CHG-2302",
                RETAIL_BRANCH_ROLE_VERSION, "BRANCH", branchId);

        assertScopedRoleAssignment(accountCommand, "account-scope-2301",
                RETAIL_ROLE_VERSION, "ACCOUNT", accountId);
        assertScopedRoleAssignment(branchCommand, "branch-scope-2302",
                RETAIL_BRANCH_ROLE_VERSION, "BRANCH", branchId);
    }

    @Test
    void persistsOptionalAssignmentExpiry() throws Exception {
        Instant expiresAt = Instant.now().plusSeconds(30L * 24 * 60 * 60)
                .truncatedTo(ChronoUnit.MICROS);
        ResponseEntity<String> submitted = post(
                "/internal/v1/provisioning/requests",
                "operator-token",
                assignRoleCommand("Temporary access", "CHG-2201", expiresAt),
                "temporary-access-2201");
        String requestId = jsonField(submitted, "requestId");
        String payloadHash = jsonField(submitted, "payloadHash");

        assertThat(post("/internal/v1/provisioning/requests/" + requestId + "/approve",
                "approver-token", hashBody(payloadHash), null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(post("/internal/v1/provisioning/requests/" + requestId + "/apply",
                "operator-token", hashBody(payloadHash), null).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        UUID assignmentId = jdbcTemplate.queryForObject("""
                SELECT assignment_id
                FROM identity_schema.role_assignment
                WHERE user_id = ? AND role_version_id = ? AND assigned_by = ?
                """, UUID.class, TARGET_ID, RETAIL_ROLE_VERSION, OPERATOR_ID.toString());
        java.sql.Timestamp storedExpiry = jdbcTemplate.queryForObject("""
                SELECT expires_at
                FROM identity_schema.role_assignment
                WHERE assignment_id = ?
                """, java.sql.Timestamp.class, assignmentId);

        assertThat(storedExpiry).isNotNull();
        assertThat(storedExpiry.toInstant()).isEqualTo(expiresAt);
    }

    @Test
    void requestReadAllowsMappedApproversButRejectsUnrelatedClientRoles() {
        ResponseEntity<String> submitted = post(
                "/internal/v1/provisioning/requests",
                "operator-token",
                assignRoleCommand("Read authorization", "CHG-2101"),
                "read-authorization-2101");
        String requestId = jsonField(submitted, "requestId");

        assertThat(get("/internal/v1/provisioning/requests/" + requestId, "approver-token")
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/internal/v1/provisioning/requests/" + requestId, "wrong-role-token")
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void concurrentSubmissionReplaysCreateOneRequestAndOneAuditRecord() throws Exception {
        String command = assignRoleCommand("Concurrent submission", "CHG-2250");
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<ResponseEntity<String>> first = executor.submit(() ->
                    post("/internal/v1/provisioning/requests",
                            "operator-token", command, "concurrent-assign-2250"));
            Future<ResponseEntity<String>> second = executor.submit(() ->
                    post("/internal/v1/provisioning/requests",
                            "operator-token", command, "concurrent-assign-2250"));
            ResponseEntity<String> firstResponse = first.get();
            ResponseEntity<String> secondResponse = second.get();

            assertThat(firstResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(secondResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(jsonField(firstResponse, "requestId"))
                    .isEqualTo(jsonField(secondResponse, "requestId"));
            assertThat(count("identity_schema.provisioning_request")).isEqualTo(1);
            assertThat(count("identity_schema.provisioning_audit")).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void allowsRevokingSupportedBranchScopedAssignments() throws Exception {
        UUID assignmentId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        try (Connection connection = migratorConnection();
                var insert = connection.prepareStatement("""
                        INSERT INTO identity_schema.role_assignment
                            (assignment_id, user_id, role_version_id, scope_type, scope_id,
                             status, assigned_by, valid_from)
                        VALUES (?, ?, ?, 'BRANCH', ?, 'ACTIVE', 'test-operator', CURRENT_TIMESTAMP)
                        """)) {
            insert.setObject(1, assignmentId);
            insert.setObject(2, TARGET_ID);
            insert.setObject(3, RETAIL_BRANCH_ROLE_VERSION);
            insert.setString(4, branchId.toString());
            insert.executeUpdate();
        }

        String command = """
                {"action":"REVOKE_ASSIGNMENT","targetUserId":"%s",
                 "assignmentId":"%s","reason":"Access removed","ticketReference":"CHG-3501"}
                """.formatted(TARGET_ID, assignmentId);
        assertThat(post("/internal/v1/provisioning/dry-runs", "operator-token", command, null)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void enforcesDatabaseRoleBoundariesAndImmutableWorkflowState() throws Exception {
        assertThatThrownBy(() -> executeAs(APP, APP_PASSWORD,
                "UPDATE identity_schema.role_assignment SET status = 'REVOKED'"))
                .isInstanceOf(java.sql.SQLException.class)
                .hasMessageContaining("permission denied");
        assertThatThrownBy(() -> executeAs(APP, APP_PASSWORD, """
                INSERT INTO identity_schema.retail_seed_run
                    (run_id, seed_code, actor_subject, idempotency_key, payload_hash,
                     reason, ticket_reference, status, identity_user_id)
                VALUES ('11111111-1111-4111-8111-111111111111', 'DEMO-CUST-001',
                    'actor', 'key', '%s', 'reason', 'ticket', 'PREPARING',
                    '22222222-2222-4222-8222-222222222222')
                """.formatted("0".repeat(64))))
                .isInstanceOf(java.sql.SQLException.class)
                .hasMessageContaining("permission denied");
        assertThatThrownBy(() -> executeAs(PROVISIONER, PROVISIONER_PASSWORD,
                "UPDATE identity_schema.user_identity SET status = 'DISABLED'"))
                .isInstanceOf(java.sql.SQLException.class)
                .hasMessageContaining("permission denied");

        ResponseEntity<String> submitted = post(
                "/internal/v1/provisioning/requests",
                "operator-token",
                assignRoleCommand("Approved access", "CHG-2501"),
                "state-transition-2501");
        String requestId = jsonField(submitted, "requestId");
        assertThatThrownBy(() -> executeAs(MIGRATOR, MIGRATOR_PASSWORD,
                "UPDATE identity_schema.provisioning_request SET status = 'COMPLETED' "
                        + "WHERE request_id = '" + requestId + "'"))
                .isInstanceOf(java.sql.SQLException.class)
                .hasMessageContaining("Invalid provisioning request status transition");

        String payloadHash = jsonField(submitted, "payloadHash");
        assertThat(post("/internal/v1/provisioning/requests/" + requestId + "/approve",
                "approver-token", hashBody(payloadHash), null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(post("/internal/v1/provisioning/requests/" + requestId + "/apply",
                "approver-token", hashBody(payloadHash), null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> executeAs(MIGRATOR, MIGRATOR_PASSWORD,
                "UPDATE identity_schema.provisioning_approval SET approved_at = CURRENT_TIMESTAMP "
                        + "WHERE request_id = '" + requestId + "'"))
                .isInstanceOf(java.sql.SQLException.class)
                .hasMessageContaining("Provisioning approvals are immutable");
    }

    @Test
    void revokesOnlyTheApprovedActiveAssignment() throws Exception {
        UUID assignmentId = UUID.randomUUID();
        UUID overlappingAssignmentId = UUID.randomUUID();
        try (Connection connection = migratorConnection();
                var insert = connection.prepareStatement("""
                        INSERT INTO identity_schema.role_assignment
                            (assignment_id, user_id, role_version_id, scope_type, scope_id,
                             status, assigned_by, valid_from)
                        VALUES (?, ?, ?, 'SELF', ?, 'ACTIVE', 'test-operator', CURRENT_TIMESTAMP)
                        """)) {
            for (UUID id : List.of(assignmentId, overlappingAssignmentId)) {
                insert.setObject(1, id);
                insert.setObject(2, TARGET_ID);
                insert.setObject(3, RETAIL_ROLE_VERSION);
                insert.setString(4, PARTY_ID.toString());
                insert.executeUpdate();
            }
        }

        String command = """
                {"action":"REVOKE_ASSIGNMENT","targetUserId":"%s",
                 "assignmentId":"%s","reason":"Access removed","ticketReference":"CHG-3001"}
                """.formatted(TARGET_ID, assignmentId);
        ResponseEntity<String> submitted = post(
                "/internal/v1/provisioning/requests", "operator-token", command, "revoke-3001");
        String requestId = jsonField(submitted, "requestId");
        String payloadHash = jsonField(submitted, "payloadHash");
        assertThat(post("/internal/v1/provisioning/requests/" + requestId + "/approve",
                "approver-token", hashBody(payloadHash), null).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<String> applied = post(
                "/internal/v1/provisioning/requests/" + requestId + "/apply",
                "operator-token", hashBody(payloadHash), null);
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.role_assignment WHERE assignment_id = ?
                """, String.class, assignmentId)).isEqualTo("REVOKED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.role_assignment WHERE assignment_id = ?
                """, String.class, overlappingAssignmentId)).isEqualTo("ACTIVE");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.role_assignment
                WHERE user_id = ? AND role_version_id = ? AND scope_type = 'SELF'
                  AND scope_id = ? AND status = 'ACTIVE'
                """, Integer.class, TARGET_ID, RETAIL_ROLE_VERSION, PARTY_ID.toString())).isEqualTo(1);
    }

    private ResponseEntity<String> post(
            String path, String token, String body, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Correlation-ID", "provisioner-test-" + UUID.randomUUID());
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        return restTemplate.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(path, HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
    }

    private String assignRoleCommand(String reason, String ticket) {
        return scopedRoleCommand(reason, ticket, RETAIL_ROLE_VERSION, "SELF", PARTY_ID);
    }

    private String scopedRoleCommand(
            String reason, String ticket, UUID roleVersionId, String scopeType, UUID scopeId) {
        return """
                {"action":"ASSIGN_ROLE","targetUserId":"%s","roleVersionId":"%s",
                 "scopeType":"%s","scopeId":"%s","validFrom":"%s",
                 "reason":"%s","ticketReference":"%s"}
                """.formatted(TARGET_ID, roleVersionId, scopeType, scopeId,
                Instant.now().minusSeconds(10), reason, ticket);
    }

    private void assertScopedRoleAssignment(
            String command, String idempotencyKey, UUID roleVersionId,
            String scopeType, UUID scopeId) {
        ResponseEntity<String> submitted = post(
                "/internal/v1/provisioning/requests",
                "operator-token", command, idempotencyKey);
        assertThat(submitted.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = jsonField(submitted, "requestId");
        String payloadHash = jsonField(submitted, "payloadHash");

        assertThat(post("/internal/v1/provisioning/requests/" + requestId + "/approve",
                "approver-token", hashBody(payloadHash), null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(post("/internal/v1/provisioning/requests/" + requestId + "/apply",
                "operator-token", hashBody(payloadHash), null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.role_assignment
                WHERE user_id = ? AND role_version_id = ? AND scope_type = ?
                  AND scope_id = ? AND status = 'ACTIVE'
                """, Integer.class, TARGET_ID, roleVersionId, scopeType, scopeId.toString()))
                .isEqualTo(1);
    }

    private String assignRoleCommand(String reason, String ticket, Instant expiresAt) {
        return assignRoleCommand(reason, ticket).replace("\"reason\":",
                "\"expiresAt\":\"" + expiresAt + "\",\"reason\":");
    }

    private String hashBody(String hash) {
        return "{\"payloadHash\":\"" + hash + "\"}";
    }

    private String jsonField(ResponseEntity<String> response, String name) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(response.getBody()).get(name).asText();
        } catch (Exception exception) {
            throw new IllegalStateException("Test response is not valid JSON", exception);
        }
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private static void executeAs(String username, String password, String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), username, password);
                var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static Jwt jwt(String token, String subject, List<String> roles) {
        Instant now = Instant.now();
        return Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(subject)
                .audience(List.of(AUDIENCE))
                .claim("resource_access", Map.of(
                        "identity-provisioner-cli", Map.of("roles", roles)))
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(300))
                .build();
    }

    private static void addMapping(
            java.sql.PreparedStatement insert, UUID userId, String subject, UUID partyId)
            throws Exception {
        insert.setObject(1, userId);
        insert.setString(2, ISSUER);
        insert.setString(3, subject);
        insert.setObject(4, partyId);
        insert.executeUpdate();
    }

    private static Connection migratorConnection() throws Exception {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD);
    }

    private static String currentFlywayVersion() throws Exception {
        try (Connection connection = migratorConnection();
                var statement = connection.createStatement();
                var result = statement.executeQuery("""
                        SELECT version
                        FROM identity_schema.flyway_schema_history
                        WHERE success
                        ORDER BY installed_rank DESC
                        LIMIT 1
                        """)) {
            assertThat(result.next()).isTrue();
            return result.getString("version");
        }
    }
}
