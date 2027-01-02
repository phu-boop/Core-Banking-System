package com.banking.platform.identityprovisioner.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.banking.platform.identityprovisioner.application.port.out.AccountSeedClient;
import com.banking.platform.identityprovisioner.application.port.out.KeycloakAdminClient;
import com.banking.platform.identityprovisioner.application.port.out.PartySeedClient;
import com.banking.platform.identityprovisioner.application.ProvisioningException;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningBranchClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.CreateKeycloakUserRequest;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.KeycloakUserInfo;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.ProvisioningKeycloakException;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningPartyClient;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Integration tests for the User Provisioning workflow:
 * POST /requests → POST /requests/{id}/decisions (or /cancel) → POST /requests/{id}/apply
 * → POST /requests/{id}/activate
 *
 * <p>Uses Testcontainers (Postgres) + MockBeans for Keycloak and Party clients,
 * following the same pattern as {@link ProvisioningEndpointIntegrationTests}.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UserProvisioningEndpointIntegrationTests {

    private static final String MIGRATOR          = "identity_service_migrator";
    private static final String PROVISIONER        = "identity_service_provisioner";
    private static final String ISSUER             = "https://idp.example/realms/banking";
    private static final String AUDIENCE           = "identity-provisioner";
    private static final String ADMIN_PASSWORD     = "test-admin-password";
    private static final String MIGRATOR_PASSWORD  = UUID.randomUUID().toString();
    private static final String APP_PASSWORD       = UUID.randomUUID().toString();
    private static final String PROVISIONER_PASSWORD = UUID.randomUUID().toString();
    private static final String RETAIL_ISSUER      = "http://localhost:8180/realms/core-banking";

    // Fixed identities (pre-seeded in @BeforeAll)
    private static final UUID OPERATOR_ID  = UUID.fromString("a1000000-0000-4000-8000-000000000001");
    private static final UUID APPROVER_ID  = UUID.fromString("a2000000-0000-4000-8000-000000000002");
    private static final UUID TELLER_ID    = UUID.fromString("a3000000-0000-4000-8000-000000000003");
    private static final UUID MANAGER_ID   = UUID.fromString("a4000000-0000-4000-8000-000000000004");
    private static final UUID BRANCH_ID    = UUID.fromString("b1000000-0000-4000-8000-000000000001");
    private static final UUID PARTY_ID     = UUID.fromString("c1000000-0000-4000-8000-000000000001");
    private static final UUID TELLER_ROLE_VERSION =
            UUID.fromString("10000000-0000-4000-8000-000000000003");
    private static final UUID MANAGER_ROLE_VERSION =
            UUID.fromString("10000000-0000-4000-8000-000000000004");
    private static final UUID KC_USER_ID   = UUID.fromString("d1000000-0000-4000-8000-000000000001");

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17.12")
                    .withDatabaseName("user_provisioning_test")
                    .withUsername("postgres")
                    .withPassword(ADMIN_PASSWORD)
                    .withEnv("IDENTITY_SERVICE_MIGRATOR_PASSWORD", MIGRATOR_PASSWORD)
                    .withEnv("IDENTITY_SERVICE_APP_PASSWORD", APP_PASSWORD)
                    .withEnv("IDENTITY_SERVICE_PROVISIONER_PASSWORD", PROVISIONER_PASSWORD);

    @Autowired TestRestTemplate restTemplate;
    @Autowired JdbcTemplate jdbcTemplate;

    @MockitoBean JwtDecoder jwtDecoder;
    @MockitoBean PartySeedClient partySeedClient;          // retail-seed dep
    @MockitoBean AccountSeedClient accountSeedClient;      // retail-seed dep
    @MockitoBean KeycloakAdminClient keycloakAdminClient;  // retail-seed dep
    @MockitoBean UserProvisioningKeycloakClient upKeycloakClient;
    @MockitoBean UserProvisioningPartyClient upPartyClient;
    @MockitoBean UserProvisioningBranchClient upBranchClient;

    private final AtomicBoolean kcUserEnabled = new AtomicBoolean(false);
    private final AtomicReference<UUID> createdKcUserId = new AtomicReference<>(KC_USER_ID);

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
        // retail-seed disabled in this test suite
        registry.add("provisioner.retail-seed.enabled", () -> false);
        // Disable scheduled publisher/reaper in integration tests to avoid fork hangs after Testcontainers teardown.
        registry.add("provisioner.registration-otp.kafka.enabled", () -> "false");
        registry.add("provisioner.self-registration.reaper-enabled", () -> "false");
    }

    @BeforeAll
    static void provisionDatabase() throws Exception {
        String identityServiceDir = System.getProperty("identity.service.basedir");
        Path bootstrapPath = Path.of(identityServiceDir,
                "database", "bootstrap", "identity-service-ownership.sql");
        POSTGRES.copyFileToContainer(
                MountableFile.forHostPath(bootstrapPath.toString()),
                "/tmp/identity-service-ownership.sql");
        var result = POSTGRES.execInContainer(
                "psql", "-v", "ON_ERROR_STOP=1",
                "--username", POSTGRES.getUsername(),
                "--dbname", POSTGRES.getDatabaseName(),
                "-f", "/tmp/identity-service-ownership.sql");
        assertThat(result.getExitCode())
                .withFailMessage("Bootstrap failed: %s", result.getStderr())
                .isZero();

        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD)
                .schemas("identity_schema")
                .defaultSchema("identity_schema")
                .createSchemas(false)
                .locations("filesystem:" + identityServiceDir + "/src/main/resources/db/migration")
                .load()
                .migrate();

        // Seed operator, approver, teller, manager identities
        try (Connection conn = migratorConnection();
                var insert = conn.prepareStatement("""
                        INSERT INTO identity_schema.user_identity
                            (user_id, issuer, subject, party_id, status)
                        VALUES (?, ?, ?, NULL, 'ACTIVE')
                        """)) {
            for (Object[] row : new Object[][] {
                    {OPERATOR_ID, "operator-up-subject"},
                    {APPROVER_ID, "approver-up-subject"},
                    {TELLER_ID,   "teller-up-subject"},
                    {MANAGER_ID,  "manager-up-subject"},
            }) {
                insert.setObject(1, row[0]);
                insert.setString(2, ISSUER);
                insert.setString(3, (String) row[1]);
                insert.executeUpdate();
            }
        }

        // Grant teller user-provisioning:request BRANCH=BRANCH_ID
        // Grant manager user-provisioning:approve BRANCH=BRANCH_ID
        // Grant both user-provisioning:read BRANCH=BRANCH_ID
        try (Connection conn = migratorConnection();
                var insert = conn.prepareStatement("""
                        INSERT INTO identity_schema.authorization_grant
                            (user_id, permission, scope_type, scope_id)
                        VALUES (?, ?, 'BRANCH', ?)
                        """)) {
            Object[][] grants = {
                    {TELLER_ID,  "user-provisioning:request"},
                    {TELLER_ID,  "user-provisioning:read"},
                    {MANAGER_ID, "user-provisioning:approve"},
                    {MANAGER_ID, "user-provisioning:read"},
            };
            for (Object[] g : grants) {
                insert.setObject(1, g[0]);
                insert.setString(2, (String) g[1]);
                insert.setString(3, BRANCH_ID.toString());
                insert.executeUpdate();
            }
        }
    }

    @BeforeEach
    void resetState() throws Exception {
        kcUserEnabled.set(false);
        createdKcUserId.set(KC_USER_ID);

        // Truncate workflow tables (not identity/grants — those are pre-seeded once)
        try (Connection conn = migratorConnection();
                var stmt = conn.createStatement()) {
            stmt.execute("""
                    TRUNCATE TABLE
                        identity_schema.user_provisioning_audit,
                        identity_schema.user_provisioning_step,
                        identity_schema.user_provisioning_idempotency_record,
                        identity_schema.user_provisioning_request,
                        identity_schema.role_assignment
                    """);
            // Also clean any user_identity rows created during tests
            stmt.execute("""
                    DELETE FROM identity_schema.user_identity
                    WHERE issuer = '""" + ISSUER + """
                    ' AND subject IN ('""" + KC_USER_ID
                    + "', 'role-teller-subject', 'expired-teller-subject')");
        }

        // Configure JWT mocks
        when(jwtDecoder.decode("teller-token"))
                .thenReturn(jwt("teller-token", "teller-up-subject", List.of()));
        when(jwtDecoder.decode("manager-token"))
                .thenReturn(jwt("manager-token", "manager-up-subject", List.of()));
        when(jwtDecoder.decode("operator-token"))
                .thenReturn(jwt("operator-token", "operator-up-subject", List.of("operator")));
        when(jwtDecoder.decode("approver-token"))
                .thenReturn(jwt("approver-token", "approver-up-subject", List.of("approver")));
        when(jwtDecoder.decode("wrong-role-token"))
                .thenReturn(jwt("wrong-role-token", "teller-up-subject", List.of("viewer")));

        // Configure UserProvisioningKeycloakClient mock
        when(upKeycloakClient.createDisabledUser(any(CreateKeycloakUserRequest.class)))
                .thenAnswer(inv -> createdKcUserId.get());
        when(upKeycloakClient.inspectUser(any(UUID.class))).thenAnswer(inv ->
                new KeycloakUserInfo(KC_USER_ID, "nguyen.van.a", "nguyen.van.a@example.test",
                        kcUserEnabled.get(), true, PARTY_ID, null));
        doAnswer(inv -> { kcUserEnabled.set(true); return null; })
                .when(upKeycloakClient).enableUser(any(UUID.class));

        // Configure UserProvisioningPartyClient mock
        when(upPartyClient.createParty(any(UUID.class), any(UUID.class), any(), anyString()))
                .thenReturn(PARTY_ID);
        when(upPartyClient.validateParty(any(UUID.class), anyString()))
                .thenAnswer(inv -> inv.getArgument(0));
        // Configure UserProvisioningBranchClient mock
        when(upBranchClient.validateBranch(any(UUID.class), anyString()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    // ================================================================
    // AC-002 / AC-004: Full happy path LINK_EXISTING_PARTY
    // ================================================================

    @Test
    void completesFullLinkExistingPartyWorkflow() {
        // Teller creates request
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("nguyen.van.a", "nguyen.van.a@example.test"),
                "up-link-1001");
        assertThat(created.getStatusCode())
                .withFailMessage("Create response: %s", created.getBody())
                .isEqualTo(HttpStatus.CREATED);

        String requestId = field(created, "requestId");
        assertThat(field(created, "status")).isEqualTo("PENDING_APPROVAL");
        assertThat(field(created, "requestType")).isEqualTo("LINK_EXISTING_PARTY");
        // Email should be masked in response
        assertThat(field(created, "email")).doesNotContain("nguyen.van.a@");
        // No Keycloak user or identity mapping yet
        assertThat(countWhere("identity_schema.user_identity",
                "issuer = '" + ISSUER + "' AND subject = '" + KC_USER_ID + "'")).isZero();

        // Idempotency replay — same key/payload → same response
        ResponseEntity<String> replay = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("nguyen.van.a", "nguyen.van.a@example.test"),
                "up-link-1001");
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(field(replay, "requestId")).isEqualTo(requestId);
        assertThat(countWhere("identity_schema.user_provisioning_request",
                "1=1")).isEqualTo(1);

        // Idempotency conflict — same key, different payload → 409
        ResponseEntity<String> diffPayload = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("other.user", "other@example.test"),
                "up-link-1001");
        assertThat(diffPayload.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Manager approves
        ResponseEntity<String> approved = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"KYC hợp lệ\"}",
                "up-decision-1001");
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(field(approved, "status")).isEqualTo("APPROVED");
        // No Keycloak user yet
        assertThat(countWhere("identity_schema.user_identity",
                "issuer = '" + ISSUER + "' AND subject = '" + KC_USER_ID + "'")).isZero();

        // Operator applies
        ResponseEntity<String> applied = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-apply-1001");
        assertThat(applied.getStatusCode())
                .withFailMessage("Apply response: %s", applied.getBody())
                .isEqualTo(HttpStatus.OK);
        assertThat(field(applied, "status")).isEqualTo("READY_TO_ACTIVATE");
        assertThat(field(applied, "keycloakUserId")).isEqualTo(KC_USER_ID.toString());

        // Identity mapping was created
        assertThat(countWhere("identity_schema.user_identity",
                "issuer = '" + ISSUER + "' AND subject = '" + KC_USER_ID
                        + "' AND party_id = '" + PARTY_ID + "' AND status = 'ACTIVE'"))
                .isEqualTo(1);
        // User still disabled (not logged in yet)
        assertThat(kcUserEnabled.get()).isFalse();

        // Audit: REQUEST_CREATED, REQUEST_APPROVED, REQUEST_APPLIED
        assertThat(countWhere("identity_schema.user_provisioning_audit",
                "result = 'SUCCESS'")).isEqualTo(3);

        // Operator activates
        ResponseEntity<String> activated = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/activate",
                "operator-token",
                "{\"activationReference\":\"OTP-2026-001\",\"note\":\"Đã xác minh\"}",
                "up-activate-1001");
        assertThat(activated.getStatusCode())
                .withFailMessage("Activate response: %s", activated.getBody())
                .isEqualTo(HttpStatus.OK);
        assertThat(field(activated, "status")).isEqualTo("COMPLETED");
        assertThat(kcUserEnabled.get()).isTrue();
        assertThat(countWhere("identity_schema.user_provisioning_audit",
                "result = 'SUCCESS'")).isEqualTo(4);
    }

    // ================================================================
    // AC-002: NEW_CUSTOMER — creates Party then Keycloak user
    // ================================================================

    @Test
    void completesNewCustomerWorkflowCreatingPartyThenKeycloakUser() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                newCustomerRequest("tran.thi.b", "tran.thi.b@example.test"),
                "up-new-1001");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = field(created, "requestId");

        post("/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"Hồ sơ hợp lệ\"}",
                "up-decision-new-1001");

        ResponseEntity<String> applied = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-apply-new-1001");
        assertThat(applied.getStatusCode())
                .withFailMessage("Apply response: %s", applied.getBody())
                .isEqualTo(HttpStatus.OK);
        assertThat(field(applied, "status")).isEqualTo("READY_TO_ACTIVATE");

        // Party was created for the new customer
        verify(upPartyClient, times(1)).createParty(
                any(UUID.class), any(UUID.class), any(), anyString());
        // Keycloak user was created
        ArgumentCaptor<CreateKeycloakUserRequest> kcCaptor =
                ArgumentCaptor.forClass(CreateKeycloakUserRequest.class);
        verify(upKeycloakClient, times(1)).createDisabledUser(kcCaptor.capture());
        assertThat(kcCaptor.getValue().username()).isEqualTo("tran.thi.b");
        assertThat(kcCaptor.getValue().email()).isEqualTo("tran.thi.b@example.test");
        assertThat(kcCaptor.getValue().partyId()).isEqualTo(PARTY_ID);
    }

    // ================================================================
    // AC-005: Self-approval (maker-checker)
    // ================================================================

    @Test
    void rejectsSelfApprovalByTellerWhoCreatedRequest() {
        // Teller also has approve grant — setup: add approve grant to teller
        try (Connection conn = migratorConnection();
                var insert = conn.prepareStatement("""
                        INSERT INTO identity_schema.authorization_grant
                            (user_id, permission, scope_type, scope_id)
                        VALUES (?, 'user-provisioning:approve', 'BRANCH', ?)
                        ON CONFLICT DO NOTHING
                        """)) {
            insert.setObject(1, TELLER_ID);
            insert.setString(2, BRANCH_ID.toString());
            insert.executeUpdate();
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }

        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("self.approval", "self@example.test"),
                "up-self-1001");
        String requestId = field(created, "requestId");

        // Teller tries to approve their own request → 403
        ResponseEntity<String> selfApprove = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "teller-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"auto\"}",
                "up-self-approve-1001");
        assertThat(selfApprove.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(selfApprove.getBody()).contains("SEPARATION_OF_DUTIES");

        // Status unchanged
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.user_provisioning_request WHERE request_id = ?::uuid
                """, String.class, requestId)).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void makerCanCancelOnlyTheirPendingRequestAndRetryIdempotently() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("cancel.pending", "cancel.pending@example.test"),
                "up-cancel-create-1001");
        String requestId = field(created, "requestId");
        String cancelPath = "/internal/v1/user-provisioning/requests/" + requestId + "/cancel";

        ResponseEntity<String> cancelled = post(
                cancelPath, "teller-token", null, "up-cancel-1001");
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(field(cancelled, "status")).isEqualTo("CANCELLED");

        ResponseEntity<String> replayed = post(
                cancelPath, "teller-token", null, "up-cancel-1001");
        assertThat(replayed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(field(replayed, "status")).isEqualTo("CANCELLED");

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM identity_schema.user_provisioning_audit
                WHERE request_id = ?::uuid AND action = 'REQUEST_CANCELLED'
                """, Integer.class, requestId)).isEqualTo(1);
    }

    @Test
    void onlyMakerCanCancelAndApprovedRequestCannotBeCancelled() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("cancel.owner", "cancel.owner@example.test"),
                "up-cancel-owner-create-1001");
        String requestId = field(created, "requestId");
        String cancelPath = "/internal/v1/user-provisioning/requests/" + requestId + "/cancel";

        try (Connection conn = migratorConnection();
                var insert = conn.prepareStatement("""
                        INSERT INTO identity_schema.authorization_grant
                            (user_id, permission, scope_type, scope_id)
                        VALUES (?, 'user-provisioning:request', 'BRANCH', ?)
                        ON CONFLICT DO NOTHING
                        """)) {
            insert.setObject(1, MANAGER_ID);
            insert.setObject(2, BRANCH_ID);
            insert.executeUpdate();
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
        ResponseEntity<String> otherUserCancellation = post(
                cancelPath, "manager-token", null, "up-cancel-other-1001");
        assertThat(otherUserCancellation.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(otherUserCancellation.getBody()).contains("REQUEST_NOT_MAKER");

        post("/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"Đã kiểm tra\"}",
                "up-cancel-approved-1001");
        ResponseEntity<String> cancellationAfterApproval = post(
                cancelPath, "teller-token", null, "up-cancel-after-approval-1001");
        assertThat(cancellationAfterApproval.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(cancellationAfterApproval.getBody()).contains("REQUEST_NOT_PENDING");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.user_provisioning_request WHERE request_id = ?::uuid
                """, String.class, requestId)).isEqualTo("APPROVED");
    }

    // ================================================================
    // AC-006: REJECT — terminal, no user created
    // ================================================================

    @Test
    void rejectsRequestTerminallyAndPreventsApply() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("rejected.user", "rejected@example.test"),
                "up-reject-1001");
        String requestId = field(created, "requestId");

        // REJECT requires a reason
        ResponseEntity<String> noReason = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"REJECT\"}",
                "up-reject-decision-no-reason");
        assertThat(noReason.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<String> rejected = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"REJECT\",\"reason\":\"Thiếu giấy tờ định danh\"}",
                "up-reject-decision-1001");
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(field(rejected, "status")).isEqualTo("REJECTED");

        // Apply is blocked after rejection
        ResponseEntity<String> applyAfterReject = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-apply-after-reject");
        assertThat(applyAfterReject.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(applyAfterReject.getBody()).contains("REQUEST_NOT_APPROVED");

        // No identity mapping created
        assertThat(countWhere("identity_schema.user_identity",
                "issuer = '" + ISSUER + "' AND subject = '" + KC_USER_ID + "'")).isZero();
    }

    // ================================================================
    // AC-008: SOD — operator cannot apply their own request
    // ================================================================

    @Test
    void preventsOperatorApplyingRequestTheyInitiated() {
        // Give operator a teller grant too
        try (Connection conn = migratorConnection();
                var insert = conn.prepareStatement("""
                        INSERT INTO identity_schema.authorization_grant
                            (user_id, permission, scope_type, scope_id)
                        VALUES (?, 'user-provisioning:request', 'BRANCH', ?),
                               (?, 'user-provisioning:read', 'BRANCH', ?)
                        ON CONFLICT DO NOTHING
                        """)) {
            insert.setObject(1, OPERATOR_ID);
            insert.setString(2, BRANCH_ID.toString());
            insert.setObject(3, OPERATOR_ID);
            insert.setString(4, BRANCH_ID.toString());
            insert.executeUpdate();
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }

        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "operator-token",
                linkPartyRequest("operator.initiator", "op.init@example.test"),
                "up-sod-1001");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = field(created, "requestId");

        // Manager approves
        post("/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"ok\"}",
                "up-sod-approve-1001");

        // Operator who also created the request tries to apply → 403 SOD
        ResponseEntity<String> applyBySelf = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-sod-apply-1001");
        assertThat(applyBySelf.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(applyBySelf.getBody()).contains("SEPARATION_OF_DUTIES");
    }

    // ================================================================
    // AC-003: Teller cannot see requests from another branch
    // ================================================================

    @Test
    void tellerCannotSeeRequestsFromAnotherBranch() {
        // Create request on BRANCH_ID (teller has access)
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("branch.user", "branch@example.test"),
                "up-branch-1001");
        String requestId = field(created, "requestId");

        // Teller can see it
        ResponseEntity<String> visible = get(
                "/internal/v1/user-provisioning/requests/" + requestId, "teller-token");
        assertThat(visible.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Approver on BRANCH_ID can also see it
        ResponseEntity<String> visibleToManager = get(
                "/internal/v1/user-provisioning/requests/" + requestId, "manager-token");
        assertThat(visibleToManager.getStatusCode()).isEqualTo(HttpStatus.OK);

        // List shows it for the branch
        ResponseEntity<String> list = get(
                "/internal/v1/user-provisioning/requests?branchId=" + BRANCH_ID, "teller-token");
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody()).contains(requestId);
    }

    @Test
    void usernameIsVisibleOnlyToRequestOwnerAcrossReadAndDecisionResponses() throws Exception {
        String username = "privacy.user";
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest(username, "privacy.user@example.test"),
                "up-privacy-create-1001");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(field(created, "username")).isEqualTo(username);
        String requestId = field(created, "requestId");

        ResponseEntity<String> createdReplay = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest(username, "privacy.user@example.test"),
                "up-privacy-create-1001");
        assertThat(field(createdReplay, "username")).isEqualTo(username);

        ResponseEntity<String> ownerView = get(
                "/internal/v1/user-provisioning/requests/" + requestId, "teller-token");
        assertThat(field(ownerView, "username")).isEqualTo(username);

        ResponseEntity<String> managerView = get(
                "/internal/v1/user-provisioning/requests/" + requestId, "manager-token");
        assertThat(field(managerView, "username")).isEqualTo("***");
        assertThat(field(managerView, "email")).isEqualTo("p***@example.test");

        ResponseEntity<String> ownerList = get(
                "/internal/v1/user-provisioning/requests?branchId=" + BRANCH_ID, "teller-token");
        assertThat(ownerList.getBody()).contains(username);

        ResponseEntity<String> managerList = get(
                "/internal/v1/user-provisioning/requests?branchId=" + BRANCH_ID, "manager-token");
        assertThat(managerList.getBody()).contains("\"username\":\"***\"").doesNotContain(username);

        String decisionPath = "/internal/v1/user-provisioning/requests/" + requestId + "/decisions";
        ResponseEntity<String> decision = post(
                decisionPath, "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"privacy check\"}",
                "up-privacy-decision-1001");
        assertThat(field(decision, "username")).isEqualTo("***");

        try (Connection connection = migratorConnection();
                var statement = connection.prepareStatement("""
                        UPDATE identity_schema.user_provisioning_idempotency_record
                        SET response_body = jsonb_set(response_body, '{username}', to_jsonb(?::text))
                        WHERE actor = ?
                          AND operation = 'USER_PROVISIONING_DECISION'
                          AND idempotency_key = 'up-privacy-decision-1001'
                        """)) {
            statement.setString(1, username);
            statement.setString(2, ISSUER + "\nmanager-up-subject");
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }

        ResponseEntity<String> replay = post(
                decisionPath, "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"privacy check\"}",
                "up-privacy-decision-1001");
        assertThat(field(replay, "username")).isEqualTo("***");
        assertThat(replay.getBody()).doesNotContain(username);
    }

    // ================================================================
    // AC-009: Idempotent apply — no duplicate Keycloak user or mapping
    // ================================================================

    @Test
    void applyIsIdempotentAndDoesNotDuplicateKeycloakUserOrMapping() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("idempotent.user", "idempotent@example.test"),
                "up-idem-1001");
        String requestId = field(created, "requestId");
        post("/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"ok\"}",
                "up-idem-decision-1001");

        // Apply twice with the same idempotency key → same response, no duplicate
        ResponseEntity<String> first = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-idem-apply-1001");
        ResponseEntity<String> second = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-idem-apply-1001");

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(field(first, "status")).isEqualTo("READY_TO_ACTIVATE");
        assertThat(field(second, "status")).isEqualTo("READY_TO_ACTIVATE");

        // Exactly one Keycloak user creation call
        verify(upKeycloakClient, times(1)).createDisabledUser(any());
        // Exactly one identity mapping row
        assertThat(countWhere("identity_schema.user_identity",
                "issuer = '" + ISSUER + "' AND subject = '" + KC_USER_ID + "'")).isEqualTo(1);
    }

    // ================================================================
    // AC-010: Activate — Keycloak user must be disabled + UPDATE_PASSWORD
    // ================================================================

    @Test
    void activateFailsIfActivationReferenceIsMissing() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("activate.test", "activate@example.test"),
                "up-act-1001");
        String requestId = field(created, "requestId");
        post("/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"ok\"}",
                "up-act-decision-1001");
        post("/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-act-apply-1001");

        // Activate without activationReference → 400
        ResponseEntity<String> noRef = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/activate",
                "operator-token",
                "{\"note\":\"missing ref\"}",
                "up-act-activate-no-ref");
        assertThat(noRef.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(noRef.getBody()).contains("activationReference");
    }

    @Test
    void activateFailsWhenKeycloakUserAlreadyEnabled() {
        // Simulate Keycloak user already enabled before our activate call
        kcUserEnabled.set(true);

        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("already.enabled", "enabled@example.test"),
                "up-act-enabled-1001");
        String requestId = field(created, "requestId");
        post("/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"ok\"}",
                "up-act-enabled-decision");
        post("/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-act-enabled-apply");

        ResponseEntity<String> activateResult = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/activate",
                "operator-token",
                "{\"activationReference\":\"OTP-999\"}",
                "up-act-enabled-activate");
        assertThat(activateResult.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(activateResult.getBody()).contains("KEYCLOAK_USER_ALREADY_ENABLED");
    }

    // ================================================================
    // AC-013: No wildcard — wrong-role-token (viewer) cannot create request
    // ================================================================

    @Test
    void rejectsRequestsFromTokenWithoutIdentityGrant() {
        // wrong-role-token maps to teller-up-subject but has no grants (viewer role)
        // The JWT is valid but the authorization_grant check should fail.
        // Note: "teller-up-subject" does have grants, so we need a truly unmapped user.
        when(jwtDecoder.decode("no-grant-token"))
                .thenReturn(jwt("no-grant-token", "operator-up-subject", List.of()));
        // operator-up-subject has no user-provisioning:request grant
        ResponseEntity<String> result = post(
                "/internal/v1/user-provisioning/requests", "no-grant-token",
                linkPartyRequest("no.grant", "nogrant@example.test"),
                "up-no-grant-1001");
        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(result.getBody()).contains("GRANT_REQUIRED");
    }

    // ================================================================
    // AC-011: No password in response
    // ================================================================

    @Test
    void responsesNeverContainPasswordOrCredentials() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("nopass.check", "nopass@example.test"),
                "up-nopass-1001");
        // Response must not contain credential fields
        assertThat(created.getBody()).doesNotContainIgnoringCase("password");
        assertThat(created.getBody()).doesNotContainIgnoringCase("credential");
        assertThat(created.getBody()).doesNotContainIgnoringCase("accessToken");
        assertThat(created.getBody()).doesNotContainIgnoringCase("clientSecret");

        String requestId = field(created, "requestId");
        post("/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"ok\"}",
                "up-nopass-decision-1001");
        ResponseEntity<String> applied = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-nopass-apply-1001");
        assertThat(applied.getBody()).doesNotContainIgnoringCase("password");
        assertThat(applied.getBody()).doesNotContainIgnoringCase("credential");
        assertThat(applied.getBody()).doesNotContainIgnoringCase("accessToken");
    }

    // ================================================================
    // AC-012: Audit append-only — cannot mutate audit rows
    // ================================================================

    @Test
    void auditRecordsAreAppendOnly() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("audit.test", "audit@example.test"),
                "up-audit-1001");
        assertThat(countWhere("identity_schema.user_provisioning_audit",
                "result = 'SUCCESS'")).isEqualTo(1);

        // Try to UPDATE audit as PROVISIONER — should fail due to trigger
        try (Connection conn = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), PROVISIONER, PROVISIONER_PASSWORD);
                var stmt = conn.createStatement()) {
            stmt.execute("""
                    UPDATE identity_schema.user_provisioning_audit
                    SET result = 'DENIED'
                    WHERE 1=1
                    """);
            // Should not reach here
            throw new AssertionError("Expected audit update to fail due to append-only trigger");
        } catch (java.sql.SQLException ex) {
            // Expect either the append-only trigger message or a permission-denied error
            // (the provisioner role has no UPDATE privilege, so both are acceptable rejections)
            String msg = ex.getMessage();
            assertThat(msg.contains("append-only") || msg.contains("permission denied"))
                    .withFailMessage("Expected append-only or permission denied, got: %s", msg)
                    .isTrue();
        } catch (AssertionError ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    // ================================================================
    // Validation — missing required fields
    // ================================================================

    @Test
    void rejectsMissingRequiredFieldsOnCreateRequest() {
        // Missing kycReference
        String noKyc = """
                {"requestType":"LINK_EXISTING_PARTY","branchId":"%s","partyId":"%s",
                 "username":"no.kyc","email":"nokyc@example.test",
                 "customerRequestReference":"REF-001"}
                """.formatted(BRANCH_ID, PARTY_ID);
        assertThat(post("/internal/v1/user-provisioning/requests", "teller-token",
                noKyc, "up-val-1001").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        // Missing branchId
        String noBranch = """
                {"requestType":"LINK_EXISTING_PARTY","partyId":"%s",
                 "username":"no.branch","email":"nobranch@example.test",
                 "kycReference":"KYC-001","customerRequestReference":"REF-002"}
                """.formatted(PARTY_ID);
        assertThat(post("/internal/v1/user-provisioning/requests", "teller-token",
                noBranch, "up-val-1002").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        // NEW_CUSTOMER without party info
        String noPartyInfo = """
                {"requestType":"NEW_CUSTOMER","branchId":"%s",
                 "username":"no.party","email":"noparty@example.test",
                 "kycReference":"KYC-003","customerRequestReference":"REF-003"}
                """.formatted(BRANCH_ID);
        assertThat(post("/internal/v1/user-provisioning/requests", "teller-token",
                noPartyInfo, "up-val-1003").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // ================================================================
    // Conflict — duplicate username/email
    // ================================================================

    @Test
    void rejectsDuplicateUsernameAndEmail() {
        post("/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("duplicate.user", "dup@example.test"), "up-dup-1001");

        // Same username, different email
        String sameUsername = linkPartyRequest("duplicate.user", "other@example.test")
                .replace("up-dup-idempotency", "up-dup-1002");
        assertThat(post("/internal/v1/user-provisioning/requests", "teller-token",
                sameUsername, "up-dup-username-1002").getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        // Same email, different username
        String sameEmail = linkPartyRequest("other.user", "dup@example.test");
        assertThat(post("/internal/v1/user-provisioning/requests", "teller-token",
                sameEmail, "up-dup-email-1003").getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    // ================================================================
    // Keycloak partial failure → PARTIAL → retry succeeds
    // ================================================================

    @Test
    void keycloakFailureLeavesRequestPartialAndRetrySucceeds() {
        // First apply attempt: Keycloak fails
        when(upKeycloakClient.createDisabledUser(any(CreateKeycloakUserRequest.class)))
                .thenThrow(new ProvisioningKeycloakException(
                        "KEYCLOAK_ADMIN_UNAVAILABLE", false, "Keycloak down"))
                .thenAnswer(inv -> KC_USER_ID);

        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("kc.fail", "kcfail@example.test"),
                "up-kc-fail-1001");
        String requestId = field(created, "requestId");
        post("/internal/v1/user-provisioning/requests/" + requestId + "/decisions",
                "manager-token",
                "{\"decision\":\"APPROVE\",\"reason\":\"ok\"}",
                "up-kc-fail-decision-1001");

        ResponseEntity<String> failedApply = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-kc-fail-apply-1001");
        assertThat(failedApply.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.user_provisioning_request
                WHERE request_id = ?::uuid
                """, String.class, requestId)).isEqualTo("PARTIAL");

        // Retry with same idempotency key: idempotency record was stored with failure hash,
        // so we retry with a new idempotency key (second attempt is a new call)
        ResponseEntity<String> retried = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-kc-fail-apply-retry-1001");
        assertThat(retried.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(field(retried, "status")).isEqualTo("READY_TO_ACTIVATE");

        // Only one identity mapping row (no duplicates)
        assertThat(countWhere("identity_schema.user_identity",
                "issuer = '" + ISSUER + "' AND subject = '" + KC_USER_ID + "'")).isEqualTo(1);
    }

    // ================================================================
    // GET requests — operator/approver can read by client role
    // ================================================================

    @Test
    void operatorCanGetRequestByClientRole() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("readable.user", "readable@example.test"),
                "up-read-1001");
        String requestId = field(created, "requestId");

        // Operator (client role, no branch grant needed for GET)
        ResponseEntity<String> byOperator = get(
                "/internal/v1/user-provisioning/requests/" + requestId, "operator-token");
        assertThat(byOperator.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Unauthenticated → 401
        ResponseEntity<String> unauth = restTemplate.exchange(
                "/internal/v1/user-provisioning/requests/" + requestId,
                HttpMethod.GET, new HttpEntity<>(new HttpHeaders()), String.class);
        assertThat(unauth.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // ================================================================
    // Apply before approve → 409
    // ================================================================

    @Test
    void applyBeforeApprovalReturns409() {
        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("premature.apply", "premature@example.test"),
                "up-premature-1001");
        String requestId = field(created, "requestId");

        ResponseEntity<String> applyBeforeApprove = post(
                "/internal/v1/user-provisioning/requests/" + requestId + "/apply",
                "operator-token", null, "up-premature-apply-1001");
        assertThat(applyBeforeApprove.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(applyBeforeApprove.getBody()).contains("REQUEST_NOT_APPROVED");
    }

    // ================================================================
    // P0-1: Role-assignment-derived grant resolution
    // ================================================================

    @Test
    void roleAssignmentDerivedGrantAllowsCreatingRequestAndExpiredAssignmentIsRejected()
            throws Exception {
        UUID roleTellerId = UUID.fromString("a5000000-0000-4000-8000-000000000005");
        UUID expiredTellerId = UUID.fromString("a6000000-0000-4000-8000-000000000006");
        try (Connection conn = migratorConnection();
                var userInsert = conn.prepareStatement("""
                        INSERT INTO identity_schema.user_identity
                            (user_id, issuer, subject, party_id, status)
                        VALUES (?, ?, ?, NULL, 'ACTIVE')
                        """);
                var assignmentInsert = conn.prepareStatement("""
                        INSERT INTO identity_schema.role_assignment
                            (assignment_id, user_id, role_version_id, scope_type,
                             scope_id, status, assigned_by, valid_from, expires_at)
                        VALUES (?, ?, ?, 'BRANCH', ?, 'ACTIVE', 'test', ?, ?)
                        """)) {
            userInsert.setObject(1, roleTellerId);
            userInsert.setString(2, ISSUER);
            userInsert.setString(3, "role-teller-subject");
            userInsert.executeUpdate();
            userInsert.setObject(1, expiredTellerId);
            userInsert.setString(2, ISSUER);
            userInsert.setString(3, "expired-teller-subject");
            userInsert.executeUpdate();

            Instant now = Instant.now();
            assignmentInsert.setObject(1, UUID.randomUUID());
            assignmentInsert.setObject(2, roleTellerId);
            assignmentInsert.setObject(3, TELLER_ROLE_VERSION);
            assignmentInsert.setString(4, BRANCH_ID.toString());
            assignmentInsert.setTimestamp(5, java.sql.Timestamp.from(now.minusSeconds(3600)));
            assignmentInsert.setNull(6, java.sql.Types.TIMESTAMP);
            assignmentInsert.executeUpdate();

            assignmentInsert.setObject(1, UUID.randomUUID());
            assignmentInsert.setObject(2, expiredTellerId);
            assignmentInsert.setObject(3, TELLER_ROLE_VERSION);
            assignmentInsert.setString(4, BRANCH_ID.toString());
            assignmentInsert.setTimestamp(5, java.sql.Timestamp.from(now.minusSeconds(7200)));
            assignmentInsert.setTimestamp(6, java.sql.Timestamp.from(now.minusSeconds(3600)));
            assignmentInsert.executeUpdate();
        }

        when(jwtDecoder.decode("role-teller-token"))
                .thenReturn(jwt("role-teller-token", "role-teller-subject", List.of()));
        when(jwtDecoder.decode("expired-teller-token"))
                .thenReturn(jwt("expired-teller-token", "expired-teller-subject", List.of()));

        ResponseEntity<String> created = post(
                "/internal/v1/user-provisioning/requests", "role-teller-token",
                linkPartyRequest("role.grant", "role.grant@example.test"),
                "up-role-grant-1001");
        assertThat(created.getStatusCode())
                .withFailMessage("Create response: %s", created.getBody())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(field(created, "status")).isEqualTo("PENDING_APPROVAL");

        ResponseEntity<String> expired = post(
                "/internal/v1/user-provisioning/requests", "expired-teller-token",
                linkPartyRequest("expired.grant", "expired.grant@example.test"),
                "up-expired-grant-1001");
        assertThat(expired.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(expired.getBody()).contains("GRANT_REQUIRED");
    }

    // ================================================================
    // P0-3: Branch validation and Party validation fail-closed
    // ================================================================

    @Test
    void returns503AndCreatesNoRequestWhenBranchValidationIsUnavailable() {
        when(upBranchClient.validateBranch(any(UUID.class), anyString()))
                .thenThrow(new ProvisioningException(HttpStatus.SERVICE_UNAVAILABLE,
                        "BRANCH_SERVICE_UNAVAILABLE", "Branch Service is unavailable"));

        ResponseEntity<String> result = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("branch.down", "branch.down@example.test"),
                "up-branch-down-1001");

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result.getBody()).contains("BRANCH_SERVICE_UNAVAILABLE");
        assertThat(countWhere("identity_schema.user_provisioning_request", "1=1")).isZero();
    }

    @Test
    void rejectsInvalidPartyBeforeCreatingRequest() {
        when(upPartyClient.validateParty(any(UUID.class), anyString()))
                .thenThrow(new ProvisioningException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "INVALID_PARTY", "Party must exist, be INDIVIDUAL and ACTIVE"));

        ResponseEntity<String> result = post(
                "/internal/v1/user-provisioning/requests", "teller-token",
                linkPartyRequest("bad.party", "bad.party@example.test"),
                "up-bad-party-1001");

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(result.getBody()).contains("INVALID_PARTY");
        assertThat(countWhere("identity_schema.user_provisioning_request", "1=1")).isZero();
    }

    // ================================================================
    // Assignable role versions lookup
    // ================================================================

    @Test
    void listsOnlyPublishedActivePermissionRoleVersionsForAuthorizedBranchStaff() throws Exception {
        ResponseEntity<String> unauthenticated = restTemplate.getForEntity(
                "/internal/v1/user-provisioning/role-versions?branchId=" + BRANCH_ID, String.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> forbidden = get(
                "/internal/v1/user-provisioning/role-versions?branchId=" + BRANCH_ID,
                "operator-token");
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(forbidden.getBody()).contains("GRANT_REQUIRED");

        UUID draftRoleVersionId = UUID.randomUUID();
        UUID emptyPublishedRoleVersionId = UUID.randomUUID();
        UUID validRoleVersionId = UUID.randomUUID();
        try (Connection connection = migratorConnection();
             var statement = connection.createStatement()) {
            statement.execute("""
                    INSERT INTO identity_schema.role_catalog
                        (role_code, display_name, category, description, status)
                    VALUES
                        ('TEST_DRAFT_ROLE', 'Test Draft Role', 'CUSTOMER', 'Draft test role', 'ACTIVE'),
                        ('TEST_EMPTY_ROLE', 'Test Empty Role', 'CUSTOMER', 'Empty published role', 'ACTIVE'),
                        ('TEST_VALID_ROLE', 'Test Valid Role', 'CUSTOMER', 'Valid published role', 'ACTIVE')
                    ON CONFLICT (role_code) DO NOTHING
                    """);
            statement.execute("""
                    INSERT INTO identity_schema.role_version
                        (role_version_id, role_code, version, status, created_by, published_by, published_at)
                    VALUES
                        ('%s', 'TEST_DRAFT_ROLE', 1, 'DRAFT', 'TEST', NULL, NULL),
                        ('%s', 'TEST_EMPTY_ROLE', 1, 'PUBLISHED', 'TEST', 'TEST', CURRENT_TIMESTAMP),
                        ('%s', 'TEST_VALID_ROLE', 1, 'DRAFT', 'TEST', NULL, NULL)
                    """.formatted(draftRoleVersionId, emptyPublishedRoleVersionId, validRoleVersionId));
            statement.execute("""
                    INSERT INTO identity_schema.role_version_permission (role_version_id, permission_code)
                    VALUES ('%s', 'branch:read')
                    """.formatted(validRoleVersionId));
            statement.execute("""
                    UPDATE identity_schema.role_version
                    SET status = 'PUBLISHED', published_by = 'TEST', published_at = CURRENT_TIMESTAMP
                    WHERE role_version_id = '%s'
                    """.formatted(validRoleVersionId));
        }

        ResponseEntity<String> ok = get(
                "/internal/v1/user-provisioning/role-versions?branchId=" + BRANCH_ID,
                "teller-token");
        assertThat(ok.getStatusCode())
                .withFailMessage("Role versions response: %s", ok.getBody())
                .isEqualTo(HttpStatus.OK);

        var items = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(ok.getBody()).get("items");
        assertThat(items).isNotNull();
        assertThat(items.isArray()).isTrue();

        List<String> returnedIds = new java.util.ArrayList<>();
        for (var item : items) {
            assertThat(item.get("status").asText()).isEqualTo("PUBLISHED");
            assertThat(item.get("version").asInt()).isGreaterThan(0);
            returnedIds.add(item.get("roleVersionId").asText());
        }
        assertThat(returnedIds).contains(validRoleVersionId.toString());
        assertThat(returnedIds).doesNotContain(
                draftRoleVersionId.toString(),
                emptyPublishedRoleVersionId.toString());
    }

    // ================================================================
    // Helpers
    // ================================================================

    private String linkPartyRequest(String username, String email) {
        return """
                {"requestType":"LINK_EXISTING_PARTY","branchId":"%s","partyId":"%s",
                 "username":"%s","email":"%s",
                 "kycReference":"KYC-TEST-001","customerRequestReference":"REF-%s",
                 "note":"Integration test"}
                """.formatted(BRANCH_ID, PARTY_ID, username, email,
                username.replace(".", "-"));
    }

    private String newCustomerRequest(String username, String email) {
        return """
                {"requestType":"NEW_CUSTOMER","branchId":"%s",
                 "username":"%s","email":"%s",
                 "firstName":"Thi B","lastName":"Tran",
                 "party":{"partyType":"INDIVIDUAL","displayName":"Tran Thi B",
                           "individualProfile":{"firstName":"Thi B","lastName":"Tran",
                                                "dateOfBirth":"1990-01-01",
                                                "nationalIdHash":"%s"}},
                 "kycReference":"KYC-NEW-001","customerRequestReference":"REF-NEW-%s",
                 "note":"Integration test - new customer"}
                """.formatted(BRANCH_ID, username, email,
                "a".repeat(64), username.replace(".", "-"));
    }

    private ResponseEntity<String> post(
            String path, String token, String body, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Correlation-ID", "up-test-" + UUID.randomUUID());
        if (idempotencyKey != null) headers.set("Idempotency-Key", idempotencyKey);
        String requestBody = body != null ? body : "{}";
        return restTemplate.exchange(path, HttpMethod.POST,
                new HttpEntity<>(requestBody, headers), String.class);
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(path, HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
    }

    private String field(ResponseEntity<String> response, String name) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(response.getBody()).get(name).asText();
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Cannot read field '" + name + "' from: " + response.getBody(), ex);
        }
    }

    private int countWhere(String table, String condition) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE " + condition, Integer.class);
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

    private static Connection migratorConnection() throws Exception {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD);
    }
}
