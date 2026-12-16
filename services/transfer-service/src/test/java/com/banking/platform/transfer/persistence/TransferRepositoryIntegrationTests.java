package com.banking.platform.transfer.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.banking.platform.transfer.application.port.out.RetailTransferRepository;
import com.banking.platform.transfer.application.port.out.TransferRepository;
import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository;
import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.RetailTransferType;
import com.banking.platform.transfer.domain.TransferRecord;
import com.banking.platform.transfer.domain.TransferStatus;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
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
}
