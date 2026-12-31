package com.banking.platform.payment.persistence;

import com.banking.platform.payment.application.port.out.PaymentRepository;
import static org.assertj.core.api.Assertions.assertThat;

import com.banking.platform.payment.application.PaymentService;
import com.banking.platform.payment.domain.PaymentOutcomeRequest;
import com.banking.platform.payment.domain.PaymentRecord;
import com.banking.platform.payment.domain.PaymentStatus;
import com.banking.platform.payment.domain.SubmitPaymentRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class PaymentRepositoryIntegrationTests {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("payment_test")
            .withUsername("payment")
            .withPassword("payment");

    @MockitoBean
    JwtDecoder jwtDecoder;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.default-schema", () -> "payment_schema");
        registry.add("payment.outbox.enabled", () -> "false");
    }

    @Autowired
    PaymentRepository repository;

    @Autowired
    PaymentService service;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void paymentAndSubmissionIntentCommitAndRollbackTogether() {
        SubmitPaymentRequest request = new SubmitPaymentRequest(
                UUID.randomUUID(), "destination", new BigDecimal("100.00"), "VND", "corr");
        PaymentRecord submitted = service.submit(request, "idem-atomic", "actor", "corr");

        assertThat(repository.find(submitted.paymentId())).isPresent();
        assertThat(repository.claimNextSubmission(UUID.randomUUID(), Instant.now(),
                Instant.now().plusSeconds(120)))
                .isPresent()
                .get()
                .extracting(dispatch -> dispatch.paymentId())
                .isEqualTo(submitted.paymentId());

        SubmitPaymentRequest rolledBackRequest = new SubmitPaymentRequest(
                UUID.randomUUID(), "destination", new BigDecimal("200.00"), "VND", "corr");
        PaymentRecord rolledBack = transactionTemplate.execute(status -> {
            PaymentRecord payment = service.submit(
                    rolledBackRequest, "idem-rollback", "actor", "corr");
            status.setRollbackOnly();
            return payment;
        });

        assertThat(rolledBack).isNotNull();
        assertThat(repository.find(rolledBack.paymentId())).isEmpty();
        assertThat(repository.findIdempotency("idem-rollback", "actor",
                "payment-submit", rolledBackRequest.transferId().toString())).isEmpty();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM payment_schema.payment_submission_outbox
                WHERE payment_id = ?
                """, Integer.class, rolledBack.paymentId())).isZero();
    }

    @Test
    void expiredSubmissionIsHeldUnresolvedAndNotClaimedAgain() {
        UUID paymentId = UUID.randomUUID();
        Instant now = Instant.now();
        PaymentRecord payment = new PaymentRecord(
                paymentId, UUID.randomUUID(), new BigDecimal("100.00"), "VND",
                "destination", PaymentStatus.PENDING_SUBMISSION, null, "corr", now, now);
        repository.insert(payment);
        repository.enqueueSubmission(paymentId, "actor");

        repository.claimNextSubmission(UUID.randomUUID(), now, now.plusSeconds(1));
        repository.markExpiredSubmissionsForReconciliation(now.plusSeconds(2));

        assertThat(repository.find(paymentId))
                .isPresent()
                .get()
                .extracting(PaymentRecord::status)
                .isEqualTo(PaymentStatus.UNRESOLVED);
        assertThat(repository.claimNextSubmission(UUID.randomUUID(), now.plusSeconds(3),
                now.plusSeconds(123))).isEmpty();
    }

    @Test
    void verifiedTerminalReconciliationResolvesHeldSubmission() {
        UUID paymentId = UUID.randomUUID();
        Instant now = Instant.now();
        PaymentRecord payment = new PaymentRecord(
                paymentId, UUID.randomUUID(), new BigDecimal("100.00"), "VND",
                "destination", PaymentStatus.PENDING_SUBMISSION, null, "corr", now, now);
        repository.insert(payment);
        repository.enqueueSubmission(paymentId, "actor");
        repository.claimNextSubmission(UUID.randomUUID(), now, now.plusSeconds(1));
        repository.markExpiredSubmissionsForReconciliation(now.plusSeconds(2));

        PaymentRecord result = service.recordOutcome(paymentId,
                new PaymentOutcomeRequest("SETTLED", "PROVIDER_QUERY",
                        "provider-ref", "corr"));

        assertThat(result.status()).isEqualTo(PaymentStatus.SETTLED);
        assertThat(repository.claimNextSubmission(UUID.randomUUID(), now.plusSeconds(3),
                now.plusSeconds(123))).isEmpty();
    }

    @Test
    void persistsPaymentAndUnresolvedOutcomeWithoutCrossSchemaForeignKey() {
        UUID paymentId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        PaymentRecord payment = new PaymentRecord(
                paymentId, transferId, new BigDecimal("125.5000"), "VND",
                "dest-reference", PaymentStatus.PENDING_SUBMISSION, null,
                "correlation", now, now);

        repository.insert(payment);
        repository.recordOutcome(paymentId, UUID.randomUUID(), "UNRESOLVED",
                "PROVIDER_QUERY", null, "correlation");
        repository.updateStatus(paymentId, PaymentStatus.UNRESOLVED, null);

        assertThat(repository.find(paymentId))
                .isPresent()
                .get()
                .extracting(PaymentRecord::status)
                .isEqualTo(PaymentStatus.UNRESOLVED);
    }

    @Test
    void idempotencyReplayReturnsExistingPaymentAndConflictPayloadUsesSeparateHash() {
        UUID paymentId = UUID.randomUUID();
        Instant now = Instant.now();
        PaymentRecord payment = new PaymentRecord(
                paymentId, UUID.randomUUID(), new BigDecimal("100.0000"), "VND",
                "dest-reference", PaymentStatus.PENDING_SUBMISSION, null,
                "correlation", now, now);

        repository.insert(payment);
        repository.saveIdempotency("idem-payment", "actor", "payment-submit",
                payment.transferId().toString(), "payload-hash", paymentId);

        assertThat(repository.findIdempotency(
                "idem-payment", "actor", "payment-submit",
                payment.transferId().toString()))
                .isPresent()
                .get()
                .extracting(record -> record.payloadHash())
                .isEqualTo("payload-hash");
    }

    @Test
    void terminalStatusCannotBeOverwrittenByConditionalUpdateOrExpiredLease() {
        UUID paymentId = UUID.randomUUID();
        Instant now = Instant.now();
        PaymentRecord payment = new PaymentRecord(
                paymentId, UUID.randomUUID(), new BigDecimal("500.0000"), "VND",
                "dest-reference", PaymentStatus.PENDING_SUBMISSION, null,
                "correlation", now, now);

        repository.insert(payment);
        repository.enqueueSubmission(paymentId, "actor");
        repository.claimNextSubmission(UUID.randomUUID(), now, now.plusSeconds(1));

        assertThat(repository.updateStatusIfNotTerminal(
                paymentId, PaymentStatus.SETTLED, "prov-ref-1")).isTrue();
        assertThat(repository.updateStatusIfNotTerminal(
                paymentId, PaymentStatus.FAILED, "prov-ref-stale")).isFalse();
        assertThat(repository.find(paymentId))
                .isPresent()
                .get()
                .extracting(PaymentRecord::status, PaymentRecord::providerReference)
                .containsExactly(PaymentStatus.SETTLED, "prov-ref-1");

        int held = repository.markExpiredSubmissionsForReconciliation(now.plusSeconds(2));
        assertThat(held).isZero();
        assertThat(repository.find(paymentId))
                .isPresent()
                .get()
                .extracting(PaymentRecord::status)
                .isEqualTo(PaymentStatus.SETTLED);
        assertThat(jdbc.queryForObject("""
                SELECT status FROM payment_schema.payment_submission_outbox
                WHERE payment_id = ?
                """, String.class, paymentId)).isEqualTo("COMPLETED");
    }
}
