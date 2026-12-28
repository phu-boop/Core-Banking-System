package com.banking.platform.transfer.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.banking.platform.transfer.application.port.out.RetailTransferRepository;
import com.banking.platform.transfer.application.port.out.TransferRepository;
import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository;
import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.RetailTransferType;
import com.banking.platform.transfer.domain.TransferRecord;
import com.banking.platform.transfer.domain.TransferStatus;
import com.banking.platform.transfer.integration.IdentityPrincipalClient;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class TransferRepositoryIntegrationTests {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("transfer_test")
            .withUsername("transfer")
            .withPassword("transfer")
            .withInitScript("db/transfer-roles.sql");

    @MockBean
    JwtDecoder jwtDecoder;
    @MockBean
    IdentityPrincipalClient identityPrincipalClient;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "transfer_service_app");
        registry.add("spring.datasource.password", () -> "app-test-password");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.user", () -> "transfer_service_migrator");
        registry.add("spring.flyway.password", () -> "migrator-test-password");
        registry.add("spring.flyway.schemas", () -> "transfer_schema");
        registry.add("spring.flyway.default-schema", () -> "transfer_schema");
        registry.add("transfer.events.outbox.enabled", () -> "false");
        registry.add("spring.kafka.bootstrap-servers", () -> "localhost:9092");
    }

    @Autowired
    TransferRepository repository;

    @Autowired
    RetailTransferRepository retailRepository;

    @Autowired
    TransferEventOutboxRepository eventOutbox;

    @Autowired
    DataSource dataSource;

    @Autowired
    TestRestTemplate restTemplate;

    @Test
    void persistsAndReadsTransferWithoutCrossSchemaForeignKey() {
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        TransferRecord transfer = new TransferRecord(
                transferId, UUID.randomUUID(), "CORPORATE_OUTBOUND", "operation-ref",
                new BigDecimal("125.5000"), "USD", UUID.randomUUID(), 1,
                "PENDING", TransferStatus.PENDING_APPROVAL, "maker", "correlation",
                now, now);

        repository.insert(transfer);

        assertThat(repository.find(transferId))
                .isPresent()
                .get()
                .extracting(TransferRecord::status)
                .isEqualTo(TransferStatus.PENDING_APPROVAL);
    }

    @Test
    void returnsAccessDeniedWhenIdentityMappingIsMissing() throws Exception {
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        repository.insert(new TransferRecord(
                transferId, UUID.randomUUID(), "CORPORATE_OUTBOUND",
                "identity-missing-probe", new BigDecimal("100.00"), "USD",
                UUID.randomUUID(), 1, "PENDING", TransferStatus.PENDING_APPROVAL,
                "maker-subject", "correlation", now, now));
        when(jwtDecoder.decode("missing-identity-token"))
                .thenReturn(jwt("missing-identity-token", "unknown-subject", Map.of()));
        when(identityPrincipalClient.get("missing-identity-token"))
                .thenThrow(new org.springframework.security.access.AccessDeniedException(
                        "Identity mapping is not active"));
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("missing-identity-token");

        ResponseEntity<String> response = restTemplate.exchange(
                "/v1/transfers/" + transferId,
                HttpMethod.GET,
                new HttpEntity<>(headers),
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
    void publicTransferReadRequiresOwnerOrExplicitReadGrant() {
        UUID transferId = UUID.randomUUID();
        UUID organizationId = UUID.randomUUID();
        Instant now = Instant.now();
        repository.insert(new TransferRecord(
                transferId, organizationId, "CORPORATE_OUTBOUND",
                "private-operation-reference", new BigDecimal("125.00"), "USD",
                UUID.randomUUID(), 1, "PENDING", TransferStatus.PENDING_APPROVAL,
                "maker-subject", "correlation", now, now));
        when(jwtDecoder.decode("transfer-owner-token"))
                .thenReturn(jwt("transfer-owner-token", "maker-subject", Map.of()));
        when(jwtDecoder.decode("transfer-stranger-token"))
                .thenReturn(jwt("transfer-stranger-token", "stranger-subject", Map.of()));
        when(jwtDecoder.decode("transfer-reader-token"))
                .thenReturn(jwt("transfer-reader-token", "reader-subject",
                        Map.of("transfer_permissions", List.of("transfer:read"))));
        when(jwtDecoder.decode("transfer-scoped-reader-token"))
                .thenReturn(jwt("transfer-scoped-reader-token", "scoped-reader-subject",
                        Map.of("transfer_grants", List.of(Map.of(
                                "permission", "transfer:read",
                                "scopeType", "TRANSFER",
                                "scopeId", transferId.toString())))));
        when(identityPrincipalClient.get("transfer-owner-token"))
                .thenReturn(principal());
        when(identityPrincipalClient.get("transfer-stranger-token"))
                .thenReturn(principal());
        when(identityPrincipalClient.get("transfer-reader-token"))
                .thenReturn(principal(new IdentityPrincipalClient.IdentityPrincipal.Grant(
                        "transfer:read", "ORGANIZATION", organizationId.toString())));
        when(identityPrincipalClient.get("transfer-scoped-reader-token"))
                .thenReturn(principal());

        ResponseEntity<String> owner = getTransfer(transferId, "transfer-owner-token");
        ResponseEntity<String> unrelated = getTransfer(transferId, "transfer-stranger-token");
        ResponseEntity<String> reader = getTransfer(transferId, "transfer-reader-token");
        ResponseEntity<String> scopedReader =
                getTransfer(transferId, "transfer-scoped-reader-token");

        assertThat(owner.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(owner.getBody()).contains("private-operation-reference");
        assertThat(unrelated.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(String.valueOf(unrelated.getBody()))
                .doesNotContain("private-operation-reference");
        assertThat(reader.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(scopedReader.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void transferExecutionRequiresRestrictedIdentityGrantBeforeChangingState() {
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        repository.insert(new TransferRecord(
                transferId, UUID.randomUUID(), "CORPORATE_OUTBOUND",
                "execution-probe", new BigDecimal("125.00"), "USD",
                UUID.randomUUID(), 1, "APPROVED", TransferStatus.APPROVED,
                "maker-subject", "correlation", now, now));
        when(jwtDecoder.decode("executor-token"))
                .thenReturn(jwt("executor-token", "executor", Map.of(
                        "transfer_permissions", List.of("transfer:execute"))));
        when(identityPrincipalClient.get("executor-token")).thenReturn(principal());
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("executor-token");

        ResponseEntity<String> response = restTemplate.exchange(
                "/v1/transfers/" + transferId + "/execute",
                HttpMethod.POST, new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(repository.find(transferId)).isPresent()
                .get().extracting(TransferRecord::status).isEqualTo(TransferStatus.APPROVED);
    }

    @Test
    void transferReadGrantCannotInvokeStateChangingRefreshEndpoints() throws SQLException {
        UUID transferId = UUID.randomUUID();
        UUID organizationId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Instant now = Instant.now();
        repository.insert(new TransferRecord(
                transferId, organizationId, "INTERBANK", "refresh-probe",
                new BigDecimal("125.00"), "USD", UUID.randomUUID(), 1,
                "PENDING", TransferStatus.PENDING_APPROVAL, "maker-subject",
                "correlation", now, now, paymentId, "PENDING"));
        TransferRecord transferBeforeRefresh = repository.find(transferId).orElseThrow();
        int auditCountBeforeRefresh = transferAuditCount(transferId);
        when(jwtDecoder.decode("refresh-reader-token"))
                .thenReturn(jwt("refresh-reader-token", "reader", Map.of()));
        when(identityPrincipalClient.get("refresh-reader-token")).thenReturn(principal(
                new IdentityPrincipalClient.IdentityPrincipal.Grant(
                        "transfer:read", "ORGANIZATION", organizationId.toString())));
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("refresh-reader-token");

        ResponseEntity<String> approvalRefresh = restTemplate.exchange(
                "/v1/transfers/" + transferId + "/approval/refresh",
                HttpMethod.POST, new HttpEntity<>(headers), String.class);
        ResponseEntity<String> paymentRefresh = restTemplate.exchange(
                "/v1/transfers/" + transferId + "/payment/refresh",
                HttpMethod.POST, new HttpEntity<>(headers), String.class);

        assertThat(approvalRefresh.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(paymentRefresh.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(repository.find(transferId)).contains(transferBeforeRefresh);
        assertThat(transferAuditCount(transferId)).isEqualTo(auditCountBeforeRefresh);
    }

    @Test
    void applicationRoleCanPerformRequiredTransferWrites() {
        UUID organizationId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        TransferRecord transfer = new TransferRecord(
                transferId, organizationId, "CORPORATE_OUTBOUND", "runtime-permissions",
                new BigDecimal("125.5000"), "USD", null, null,
                "PENDING", TransferStatus.PENDING_APPROVAL, "maker", "correlation",
                now, now);

        repository.insert(transfer);
        repository.updateApproval(
                transferId, UUID.randomUUID(), 1, "APPROVED", TransferStatus.PENDING_APPROVAL);
        repository.updatePayment(
                transferId, UUID.randomUUID(), "PENDING", TransferStatus.PROCESSING);
        String corporateIdempotencyKey = "corporate-" + UUID.randomUUID();
        repository.saveIdempotency(
                corporateIdempotencyKey, "maker", organizationId,
                "CORPORATE_OUTBOUND", "a".repeat(64), transferId);
        repository.audit(
                transferId, "maker", "APPROVAL", UUID.randomUUID(), 1,
                "APPROVED", "correlation");

        assertThat(repository.find(transferId)).isPresent();
        assertThat(repository.findIdempotentTransfer(
                corporateIdempotencyKey, "maker", organizationId,
                "CORPORATE_OUTBOUND")).isPresent();

        UUID retailTransferId = UUID.randomUUID();
        String retailIdempotencyKey = "retail-" + UUID.randomUUID();
        RetailTransferRecord retailTransfer = new RetailTransferRecord(
                retailTransferId, UUID.randomUUID(), RetailTransferType.INTERNAL,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "VND", TransferStatus.ACCEPTED,
                null, "retail-correlation", now, now);

        retailRepository.insert(retailTransfer);
        retailRepository.updateStatus(
                retailTransferId, TransferStatus.SETTLED, UUID.randomUUID());
        retailRepository.saveIdempotency(
                retailIdempotencyKey, "maker", "branch:scope",
                "retail-internal-transfer", "b".repeat(64), null, retailTransferId);
        retailRepository.audit(
                retailTransferId, "maker", "LEDGER_POST", "SETTLED",
                "retail-correlation");

        assertThat(retailRepository.find(retailTransferId))
                .isPresent()
                .get()
                .extracting(RetailTransferRecord::status)
                .isEqualTo(TransferStatus.SETTLED);
        assertThat(retailRepository.findReplay(
                retailIdempotencyKey, "maker", "branch:scope",
                "retail-internal-transfer"))
                .isPresent();
        assertThat(retailRepository.findIdempotencyKey(retailTransferId))
                .contains(retailIdempotencyKey);
        assertThat(retailRepository.isSubmittedBy(retailTransferId, "maker")).isTrue();
        assertThat(retailRepository.isSubmittedBy(retailTransferId, "another-user")).isFalse();
        assertThat(retailRepository.isSubmittedBy(UUID.randomUUID(), "maker")).isFalse();
    }

    private ResponseEntity<String> getTransfer(UUID transferId, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(
                "/v1/transfers/" + transferId, HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
    }

    private Jwt jwt(String token, String subject, Map<String, Object> claims) {
        Instant now = Instant.now();
        return Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer("http://issuer.test")
                .subject(subject)
                .audience(List.of("transfer-service"))
                .claims(values -> values.putAll(claims))
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(300))
                .build();
    }

    private IdentityPrincipalClient.IdentityPrincipal principal(
            IdentityPrincipalClient.IdentityPrincipal.Grant... grants) {
        return new IdentityPrincipalClient.IdentityPrincipal(
                UUID.randomUUID(), null, List.of(grants));
    }

    @Test
    void applicationRoleCannotCreateDatabaseObjectsOrReadFlywayHistory() throws SQLException {
        assertPermissionDenied("CREATE SCHEMA transfer_app_probe");
        assertPermissionDenied(
                "CREATE TABLE transfer_schema.transfer_app_probe (id BIGINT)");
        assertPermissionDenied(
                "SELECT * FROM transfer_schema.flyway_schema_history");
    }

    @Test
    void applicationRoleCanPersistAndPublishTransferFailureEvents() {
        UUID transferId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        RetailTransferRecord transfer = new RetailTransferRecord(
                transferId, transactionId, RetailTransferType.INTERNAL,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "VND", TransferStatus.PROCESSING,
                null, "corr-outbox", now, now);
        retailRepository.insert(transfer);
        retailRepository.saveIdempotency("outbox-" + UUID.randomUUID(), "maker",
                "branch:scope", "retail-internal-transfer", "c".repeat(64),
                userId, transferId);

        assertThat(retailRepository.markFailed(transferId, "INSUFFICIENT_FUNDS")).isTrue();
        retailRepository.insertTransferFailedEvent(UUID.randomUUID(), transferId,
                transactionId, userId, "INSUFFICIENT_FUNDS", "corr-outbox", now);

        var claimed = eventOutbox.claimNext(now.plusSeconds(1), now.plusSeconds(60))
                .orElseThrow();
        assertThat(claimed.aggregateId()).isEqualTo(transferId);
        assertThat(claimed.payload()).contains(userId.toString(), transferId.toString());
        eventOutbox.markPublished(claimed.eventId(), now.plusSeconds(2));
        assertThat(eventOutbox.claimNext(now.plusSeconds(3), now.plusSeconds(60))).isEmpty();
    }

    private void assertPermissionDenied(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            SQLException exception = assertThrows(SQLException.class, () -> statement.execute(sql));
            assertThat(exception.getSQLState()).isEqualTo("42501");
        }
    }

    private int transferAuditCount(UUID transferId) throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT count(*) FROM transfer_schema.transfer_audit WHERE transfer_id=?")) {
            statement.setObject(1, transferId);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }
}
