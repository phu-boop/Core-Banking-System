package com.banking.platform.identityprovisioner.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.identityprovisioner.application.port.out.RegistrationOtpPublisher;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.CreateKeycloakUserRequest;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.KeycloakUserInfo;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningPartyClient;
import java.nio.file.Path;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/**
 * Integration tests for the public self-registration API:
 * POST /v1/user-provisioning/self-registration → OTP email event →
 * POST /v1/user-provisioning/self-registration/{requestId}/verify-otp.
 *
 * <p>Uses Testcontainers (Postgres) and mocks only the outbound integrations
 * (OTP publisher, Keycloak admin, Party Service) so the persistence-backed
 * verify-OTP saga runs against the real schema.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SelfRegistrationEndpointIntegrationTests {

    private static final String MIGRATOR = "identity_service_migrator";
    private static final String PROVISIONER = "identity_service_provisioner";
    private static final String ISSUER = "https://idp.example/realms/banking";
    private static final String AUDIENCE = "identity-provisioner";
    private static final String ADMIN_PASSWORD = "test-admin-password";
    private static final String MIGRATOR_PASSWORD = UUID.randomUUID().toString();
    private static final String APP_PASSWORD = UUID.randomUUID().toString();
    private static final String PROVISIONER_PASSWORD = UUID.randomUUID().toString();
    private static final UUID BRANCH_ID = UUID.fromString("b1000000-0000-4000-8000-000000000001");
    private static final UUID PARTY_ID = UUID.fromString("c1000000-0000-4000-8000-000000000001");
    private static final UUID KC_USER_ID = UUID.fromString("d1000000-0000-4000-8000-000000000001");

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17.12")
                    .withDatabaseName("self_registration_test")
                    .withUsername("postgres")
                    .withPassword(ADMIN_PASSWORD)
                    .withEnv("IDENTITY_SERVICE_MIGRATOR_PASSWORD", MIGRATOR_PASSWORD)
                    .withEnv("IDENTITY_SERVICE_APP_PASSWORD", APP_PASSWORD)
                    .withEnv("IDENTITY_SERVICE_PROVISIONER_PASSWORD", PROVISIONER_PASSWORD);

    @Autowired TestRestTemplate restTemplate;
    @Autowired JdbcTemplate jdbcTemplate;

    @MockitoBean JwtDecoder jwtDecoder;
    @SuppressWarnings("rawtypes")
    @MockitoBean org.springframework.kafka.core.KafkaTemplate kafkaTemplate;
    @MockitoBean RegistrationOtpPublisher otpPublisher;
    @MockitoBean UserProvisioningKeycloakClient keycloakClient;
    @MockitoBean UserProvisioningPartyClient partyClient;

    private final AtomicBoolean kcUserEnabled = new AtomicBoolean(false);
    private final AtomicReference<String> publishedOtp = new AtomicReference<>();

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
        registry.add("provisioner.retail-seed.enabled", () -> false);
        registry.add("provisioner.self-registration.default-branch-id",
                () -> BRANCH_ID.toString());
        // Disable Kafka outbox dispatcher in tests (no broker available)
        registry.add("provisioner.registration-otp.kafka.enabled", () -> "false");
        registry.add("provisioner.self-registration.reaper-enabled", () -> "false");
        registry.add("spring.kafka.bootstrap-servers", () -> "localhost:9999");
        // Disable Spring scheduling so the outbox/@Scheduled beans don't fire during tests
        registry.add("spring.main.allow-bean-definition-overriding", () -> "true");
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
    }

    @BeforeEach
    void resetState() throws Exception {
        kcUserEnabled.set(false);
        publishedOtp.set(null);
        try (var conn = java.sql.DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD);
                var stmt = conn.createStatement()) {
            stmt.execute("""
                    TRUNCATE TABLE
                        identity_schema.user_provisioning_idempotency_record,
                        identity_schema.user_provisioning_step,
                        identity_schema.user_provisioning_audit,
                        identity_schema.user_provisioning_request,
                        identity_schema.self_registration_rate_limit,
                        identity_schema.self_registration_rate_limit_v2,
                        identity_schema.registration_otp_outbox
                    CASCADE
                    """);
            stmt.execute("DELETE FROM identity_schema.user_identity");
        }

        when(keycloakClient.createDisabledUser(any(CreateKeycloakUserRequest.class)))
                .thenReturn(KC_USER_ID);
        when(keycloakClient.inspectUser(any(UUID.class))).thenAnswer(inv ->
                new KeycloakUserInfo(KC_USER_ID, "self.reg", "self.reg@example.test",
                        kcUserEnabled.get(), true, PARTY_ID, null));
        org.mockito.Mockito.doAnswer(inv -> {
            kcUserEnabled.set(true);
            return null;
        }).when(keycloakClient).enableUser(any(UUID.class));
        when(partyClient.createParty(any(UUID.class), any(UUID.class), any(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(PARTY_ID);
        org.mockito.Mockito.doAnswer(inv -> {
            publishedOtp.set(inv.getArgument(2));
            return null;
        }).when(otpPublisher).enqueueOtpEvent(
                any(UUID.class), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                any(java.time.Instant.class), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void completesRegistrationThroughOtpVerificationActivationAndIdentityMapping() {
        ResponseEntity<String> registered = post(
                "/v1/user-provisioning/self-registration", """
                        {"requestType":"NEW_CUSTOMER","username":"self.reg",
                         "email":"self.reg@example.test",
                         "firstName":"Van","lastName":"Nguyen",
                         "displayName":"Nguyen Van",
                         "dateOfBirth":"1990-01-01",
                         "nationalIdHash":"%s"}
                        """.formatted("a".repeat(64)),
                "self-reg-1001");
        assertThat(registered.getStatusCode())
                .withFailMessage("Register response: %s", registered.getBody())
                .isEqualTo(HttpStatus.CREATED);
        String requestId = field(registered, "requestId");
        assertThat(field(registered, "status")).isEqualTo("PENDING_OTP_VERIFICATION");
        assertThat(registered.getBody()).doesNotContain("self.reg@example.test");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.user_provisioning_request
                WHERE request_id = ?::uuid
                """, String.class, requestId)).isEqualTo("PENDING_OTP_VERIFICATION");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT otp_code_hash IS NOT NULL AND otp_salt IS NOT NULL
                FROM identity_schema.user_provisioning_request
                WHERE request_id = ?::uuid
                """, Boolean.class, requestId)).isTrue();
        verify(otpPublisher, times(1)).enqueueOtpEvent(
                any(UUID.class), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                any(java.time.Instant.class), org.mockito.ArgumentMatchers.anyString());

        String otpCode = publishedOtp.get();
        assertThat(otpCode).isNotBlank();

        ResponseEntity<String> verified = post(
                "/v1/user-provisioning/self-registration/" + requestId + "/verify-otp",
                "{\"otpCode\":\"" + otpCode + "\"}",
                "self-reg-verify-1001");
        assertThat(verified.getStatusCode())
                .withFailMessage("Verify response: %s", verified.getBody())
                .isEqualTo(HttpStatus.OK);
        assertThat(field(verified, "status")).isEqualTo("COMPLETED");

        assertThat(kcUserEnabled.get()).isTrue();
        ArgumentCaptor<CreateKeycloakUserRequest> kcCaptor =
                ArgumentCaptor.forClass(CreateKeycloakUserRequest.class);
        verify(keycloakClient, times(1)).createDisabledUser(kcCaptor.capture());
        assertThat(kcCaptor.getValue().partyId()).isEqualTo(PARTY_ID);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.user_provisioning_request
                WHERE request_id = ?::uuid
                """, String.class, requestId)).isEqualTo("COMPLETED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT party_id::text FROM identity_schema.user_provisioning_request
                WHERE request_id = ?::uuid
                """, String.class, requestId)).isEqualTo(PARTY_ID.toString());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.user_identity
                WHERE issuer = ? AND subject = ? AND party_id = ? AND status = 'ACTIVE'
                """, Integer.class, ISSUER, KC_USER_ID.toString(), PARTY_ID)).isEqualTo(1);

        // Idempotent replay of verify-otp with the same key returns the same response
        ResponseEntity<String> replay = post(
                "/v1/user-provisioning/self-registration/" + requestId + "/verify-otp",
                "{\"otpCode\":\"" + otpCode + "\"}",
                "self-reg-verify-1001");
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(field(replay, "status")).isEqualTo("COMPLETED");
        verify(keycloakClient, times(1)).createDisabledUser(any(CreateKeycloakUserRequest.class));

        // Same idempotency key with a different OTP payload must not replay success.
        ResponseEntity<String> mismatch = post(
                "/v1/user-provisioning/self-registration/" + requestId + "/verify-otp",
                "{\"otpCode\":\"000000\"}",
                "self-reg-verify-1001");
        assertThat(mismatch.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(mismatch.getBody()).contains("IDEMPOTENCY_CONFLICT");
    }

    @Test
    void rejectsWrongOtpWithoutCreatingKeycloakUserOrIdentity() {
        ResponseEntity<String> registered = post(
                "/v1/user-provisioning/self-registration", """
                        {"requestType":"NEW_CUSTOMER","username":"self.reg.wrong",
                         "email":"self.wrong@example.test",
                         "firstName":"Van","lastName":"Nguyen",
                         "displayName":"Nguyen Van",
                         "dateOfBirth":"1990-01-01"}
                        """,
                "self-reg-2001");
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = field(registered, "requestId");

        ResponseEntity<String> wrong = post(
                "/v1/user-provisioning/self-registration/" + requestId + "/verify-otp",
                "{\"otpCode\":\"000000\"}",
                "self-reg-verify-2001");
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(wrong.getBody()).contains("OTP_INVALID");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT otp_attempt_count FROM identity_schema.user_provisioning_request
                WHERE request_id = ?::uuid
                """, Integer.class, requestId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.user_provisioning_request
                WHERE request_id = ?::uuid
                """, String.class, requestId)).isEqualTo("PENDING_OTP_VERIFICATION");
        verify(keycloakClient, org.mockito.Mockito.never())
                .createDisabledUser(any(CreateKeycloakUserRequest.class));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.user_identity
                WHERE issuer = ?
                """, Integer.class, ISSUER)).isZero();
    }

    @Test
    void partyDependencyFailureSurfacesItsOwnCodeAndRetryCompletesTheRegistration() {
        org.mockito.Mockito.when(partyClient.createParty(any(UUID.class), any(UUID.class), any(),
                        org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new com.banking.platform.identityprovisioner.application.ProvisioningException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "PARTY_CLIENT_NOT_CONFIGURED",
                        "No party service client is configured for user provisioning."))
                .thenReturn(PARTY_ID);

        ResponseEntity<String> registered = post(
                "/v1/user-provisioning/self-registration", """
                        {"requestType":"NEW_CUSTOMER","username":"self.reg.retry",
                         "email":"self.retry@example.test",
                         "firstName":"Van","lastName":"Nguyen",
                         "displayName":"Nguyen Van",
                         "dateOfBirth":"1990-01-01"}
                        """,
                "self-reg-3001");
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = field(registered, "requestId");
        String otpCode = publishedOtp.get();

        ResponseEntity<String> failed = post(
                "/v1/user-provisioning/self-registration/" + requestId + "/verify-otp",
                "{\"otpCode\":\"" + otpCode + "\"}",
                "self-reg-verify-3001");
        assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(failed.getBody()).contains("PARTY_CLIENT_NOT_CONFIGURED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM identity_schema.user_provisioning_request
                WHERE request_id = ?::uuid
                """, String.class, requestId)).isEqualTo("PARTIAL");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.user_identity
                WHERE issuer = ?
                """, Integer.class, ISSUER)).isZero();

        // Retry the same request with a new idempotency key resumes the saga:
        // Party is created now, Keycloak user is created exactly once overall,
        // and the identity mapping lands with the Party reference.
        ResponseEntity<String> retried = post(
                "/v1/user-provisioning/self-registration/" + requestId + "/verify-otp",
                "{\"otpCode\":\"" + otpCode + "\"}",
                "self-reg-verify-3002");
        assertThat(retried.getStatusCode())
                .withFailMessage("Retry response: %s", retried.getBody())
                .isEqualTo(HttpStatus.OK);
        assertThat(field(retried, "status")).isEqualTo("COMPLETED");
        verify(keycloakClient, times(1))
                .createDisabledUser(any(CreateKeycloakUserRequest.class));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT party_id::text FROM identity_schema.user_provisioning_request
                WHERE request_id = ?::uuid
                """, String.class, requestId)).isEqualTo(PARTY_ID.toString());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM identity_schema.user_identity
                WHERE issuer = ? AND subject = ? AND party_id = ? AND status = 'ACTIVE'
                """, Integer.class, ISSUER, KC_USER_ID.toString(), PARTY_ID)).isEqualTo(1);
    }

    private ResponseEntity<String> post(String path, String body, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", idempotencyKey);
        headers.set("X-Correlation-ID", "self-reg-test-" + UUID.randomUUID());
        return restTemplate.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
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
}
