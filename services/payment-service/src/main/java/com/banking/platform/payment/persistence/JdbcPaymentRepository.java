package com.banking.platform.payment.persistence;

import com.banking.platform.payment.application.port.out.PaymentRepository;
import com.banking.platform.payment.application.port.out.PaymentRepository.IdempotencyRecord;
import com.banking.platform.payment.domain.PaymentRecord;
import com.banking.platform.payment.domain.PaymentStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcPaymentRepository implements PaymentRepository {
    private final JdbcTemplate jdbc;

    public JdbcPaymentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(PaymentRecord payment) {
        jdbc.update("INSERT INTO payment_schema.payments " +
                "(payment_id,transfer_id,amount,currency,destination_reference,status,provider_reference,correlation_id,created_at,updated_at) " +
                "VALUES (?,?,?,?,?,?,?,?,?,?)",
                payment.paymentId(), payment.transferId(), payment.amount(), payment.currency(),
                payment.destinationReference(), payment.status().name(), payment.providerReference(),
                payment.correlationId(), Timestamp.from(payment.createdAt()), Timestamp.from(payment.updatedAt()));
    }

    public Optional<PaymentRecord> find(UUID paymentId) {
        return jdbc.query("SELECT * FROM payment_schema.payments WHERE payment_id=?",
                rs -> rs.next() ? Optional.of(map(rs)) : Optional.empty(), paymentId);
    }

    @Override
    public Optional<PaymentRecord> findForUpdate(UUID paymentId) {
        return jdbc.query("SELECT * FROM payment_schema.payments WHERE payment_id=? FOR UPDATE",
                rs -> rs.next() ? Optional.of(map(rs)) : Optional.empty(), paymentId);
    }

    public Optional<IdempotencyRecord> findIdempotency(String key, String actor,
                                                        String operation, String businessScope) {
        return jdbc.query("SELECT payment_id,payload_hash FROM payment_schema.payment_idempotency " +
                        "WHERE idempotency_key=? AND actor_subject=? AND operation=? AND business_scope=?",
                rs -> rs.next()
                        ? Optional.of(new IdempotencyRecord(
                                UUID.fromString(rs.getString("payment_id")),
                                rs.getString("payload_hash")))
                        : Optional.empty(),
                key, actor, operation, businessScope);
    }

    public void saveIdempotency(String key, String actor, String operation, String businessScope,
                                String payloadHash, UUID paymentId) {
        jdbc.update("INSERT INTO payment_schema.payment_idempotency " +
                        "(idempotency_key,actor_subject,operation,business_scope,payload_hash,payment_id) " +
                        "VALUES (?,?,?,?,?,?)",
                key, actor, operation, businessScope, payloadHash, paymentId);
    }

    @Override
    public void enqueueSubmission(UUID paymentId, String actor) {
        jdbc.update("""
                INSERT INTO payment_schema.payment_submission_outbox
                    (payment_id, actor_subject, status)
                VALUES (?, ?, 'PENDING')
                """, paymentId, actor);
    }

    @Override
    @Transactional
    public Optional<SubmissionDispatch> claimNextSubmission(
            UUID claimToken, Instant now, Instant leaseExpiresAt) {
        var candidates = jdbc.query("""
                SELECT p.payment_id, p.transfer_id, p.amount, p.currency,
                       p.destination_reference, p.correlation_id, o.actor_subject
                FROM payment_schema.payment_submission_outbox o
                JOIN payment_schema.payments p ON p.payment_id = o.payment_id
                WHERE o.status = 'PENDING'
                ORDER BY o.created_at
                LIMIT 1
                FOR UPDATE OF o SKIP LOCKED
                """, (rs, row) -> new SubmissionDispatch(
                rs.getObject("payment_id", UUID.class),
                rs.getObject("transfer_id", UUID.class),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                rs.getString("destination_reference"),
                rs.getString("correlation_id"),
                rs.getString("actor_subject"),
                claimToken));
        if (candidates.isEmpty()) {
            return Optional.empty();
        }

        SubmissionDispatch candidate = candidates.get(0);
        int claimed = jdbc.update("""
                UPDATE payment_schema.payment_submission_outbox
                SET status = 'IN_PROGRESS', claim_token = ?, lease_expires_at = ?,
                    updated_at = ?
                WHERE payment_id = ? AND status = 'PENDING'
                """, claimToken, Timestamp.from(leaseExpiresAt), Timestamp.from(now),
                candidate.paymentId());
        return claimed == 1 ? Optional.of(candidate) : Optional.empty();
    }

    @Override
    @Transactional
    public int markExpiredSubmissionsForReconciliation(Instant now) {
        var expired = jdbc.query("""
                SELECT o.payment_id, o.actor_subject, p.correlation_id, o.claim_token
                FROM payment_schema.payment_submission_outbox o
                JOIN payment_schema.payments p ON p.payment_id = o.payment_id
                WHERE o.status = 'IN_PROGRESS' AND o.lease_expires_at <= ?
                FOR UPDATE OF o SKIP LOCKED
                """, (rs, row) -> new ExpiredSubmission(
                rs.getObject("payment_id", UUID.class),
                rs.getString("actor_subject"),
                rs.getString("correlation_id"),
                rs.getObject("claim_token", UUID.class)), Timestamp.from(now));

        int heldCount = 0;
        for (ExpiredSubmission submission : expired) {
            int held = jdbc.update("""
                    UPDATE payment_schema.payment_submission_outbox
                    SET status = 'RECONCILIATION_REQUIRED', lease_expires_at = NULL,
                        updated_at = ?
                    WHERE payment_id = ? AND status = 'IN_PROGRESS'
                        AND claim_token = ?
                    """, Timestamp.from(now), submission.paymentId(), submission.claimToken());
            if (held == 0) {
                continue;
            }
            boolean updated = updateStatusIfNotTerminal(
                    submission.paymentId(), PaymentStatus.UNRESOLVED, null);
            if (!updated) {
                resolveSubmission(submission.paymentId());
                continue;
            }
            recordOutcome(submission.paymentId(), UUID.randomUUID(), "UNRESOLVED",
                    "OUTBOX_LEASE_EXPIRED", null, submission.correlationId());
            audit(submission.paymentId(), submission.actor(), "PROVIDER_SUBMIT",
                    "UNRESOLVED", "OUTBOX_LEASE_EXPIRED", null,
                    submission.correlationId());
            heldCount++;
        }
        return heldCount;
    }

    @Override
    @Transactional
    public boolean recordSubmissionResult(SubmissionDispatch dispatch, PaymentStatus status,
                                          String outcomeSource, String providerReference) {
        String outboxStatus = status == PaymentStatus.UNRESOLVED
                ? "RECONCILIATION_REQUIRED" : "COMPLETED";
        int updated = jdbc.update("""
                UPDATE payment_schema.payment_submission_outbox
                SET status = ?, claim_token = CASE WHEN ? = 'COMPLETED'
                        THEN NULL ELSE claim_token END,
                    lease_expires_at = NULL, updated_at = ?
                WHERE payment_id = ? AND claim_token = ?
                    AND status IN ('IN_PROGRESS', 'RECONCILIATION_REQUIRED')
                """, outboxStatus, outboxStatus, Timestamp.from(Instant.now()),
                dispatch.paymentId(), dispatch.claimToken());
        if (updated == 0) {
            return false;
        }

        boolean transitioned = updateStatusIfNotTerminal(
                dispatch.paymentId(), status, providerReference);
        if (!transitioned) {
            resolveSubmission(dispatch.paymentId());
            return true;
        }
        if (status != PaymentStatus.PENDING_SUBMISSION) {
            recordOutcome(dispatch.paymentId(), UUID.randomUUID(), status.name(),
                    outcomeSource, providerReference, dispatch.correlationId());
            audit(dispatch.paymentId(), dispatch.actor(), "PROVIDER_SUBMIT",
                    status.name(), outcomeSource, providerReference,
                    dispatch.correlationId());
        }
        return true;
    }

    @Override
    public void resolveSubmission(UUID paymentId) {
        jdbc.update("""
                UPDATE payment_schema.payment_submission_outbox
                SET status = 'COMPLETED', claim_token = NULL,
                    lease_expires_at = NULL, updated_at = ?
                WHERE payment_id = ? AND status <> 'COMPLETED'
                """, Timestamp.from(Instant.now()), paymentId);
    }

    public void updateStatus(UUID paymentId, PaymentStatus status, String providerReference) {
        jdbc.update("UPDATE payment_schema.payments SET status=?,provider_reference=COALESCE(?,provider_reference),updated_at=? WHERE payment_id=?",
                status.name(), providerReference, Timestamp.from(Instant.now()), paymentId);
    }

    @Override
    public boolean updateStatusIfNotTerminal(
            UUID paymentId, PaymentStatus status, String providerReference) {
        int updated = jdbc.update(
                "UPDATE payment_schema.payments "
                        + "SET status=?, provider_reference=COALESCE(?,provider_reference), updated_at=? "
                        + "WHERE payment_id=? AND status NOT IN ('SETTLED', 'FAILED')",
                status.name(), providerReference, Timestamp.from(Instant.now()), paymentId);
        return updated == 1;
    }

    public void recordOutcome(UUID paymentId, UUID outcomeId, String outcome,
                              String outcomeSource, String providerReference, String correlationId) {
        jdbc.update("INSERT INTO payment_schema.payment_outcomes " +
                        "(outcome_id,payment_id,outcome,outcome_source,provider_reference,correlation_id) " +
                        "VALUES (?,?,?,?,?,?)",
                outcomeId, paymentId, outcome, outcomeSource, providerReference, correlationId);
    }

    public void audit(UUID paymentId, String actor, String action, String result, String outcomeSource,
                      String providerReference, String correlationId) {
        jdbc.update("INSERT INTO payment_schema.payment_audit " +
                        "(audit_id,payment_id,actor_subject,action,result,outcome_source,provider_reference,correlation_id) " +
                        "VALUES (?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), paymentId, actor, action, result, outcomeSource, providerReference, correlationId);
    }

    public boolean outcomeExists(UUID paymentId, String outcome, String outcomeSource,
                                 String providerReference) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payment_schema.payment_outcomes " +
                "WHERE payment_id=? AND outcome=? AND outcome_source=? AND COALESCE(provider_reference,'')=COALESCE(?, '')",
                Integer.class, paymentId, outcome, outcomeSource, providerReference);
        return count != null && count > 0;
    }

    private PaymentRecord map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new PaymentRecord(
                UUID.fromString(rs.getString("payment_id")),
                UUID.fromString(rs.getString("transfer_id")),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                rs.getString("destination_reference"),
                PaymentStatus.valueOf(rs.getString("status")),
                rs.getString("provider_reference"),
                rs.getString("correlation_id"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private record ExpiredSubmission(UUID paymentId, String actor,
                                     String correlationId, UUID claimToken) {
    }
}
