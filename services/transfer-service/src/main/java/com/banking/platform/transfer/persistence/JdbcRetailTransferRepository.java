package com.banking.platform.transfer.persistence;

import com.banking.platform.transfer.application.port.out.RetailTransferRepository;
import com.banking.platform.transfer.application.port.out.RetailTransferRepository.RetailIdempotencyRecord;
import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.RetailTransferType;
import com.banking.platform.transfer.domain.TransferStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcRetailTransferRepository implements RetailTransferRepository {
    private final JdbcTemplate jdbc;

    public JdbcRetailTransferRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<RetailIdempotencyRecord> findReplay(
            String key, String actor, String businessScope, String operation) {
        return jdbc.query("""
                SELECT transfer_id, payload_hash
                FROM transfer_schema.retail_transfer_idempotency
                WHERE idempotency_key = ? AND actor_subject = ? 
                  AND business_scope = ? AND operation = ?
                """, rs -> rs.next()
                        ? Optional.of(new RetailIdempotencyRecord(
                                UUID.fromString(rs.getString("transfer_id")),
                                rs.getString("payload_hash")))
                        : Optional.empty(),
                key, actor, businessScope, operation);
    }

    public void saveIdempotency(String key, String actor, String businessScope,
                                String operation, String payloadHash, UUID actorUserId,
                                UUID transferId) {
        jdbc.update("""
                INSERT INTO transfer_schema.retail_transfer_idempotency
                    (idempotency_key, actor_subject, business_scope, operation, payload_hash,
                     actor_user_id, transfer_id)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (idempotency_key, actor_subject, business_scope, operation) DO NOTHING
                """, key, actor, businessScope, operation, payloadHash, actorUserId, transferId);
    }

    public void insert(RetailTransferRecord transfer) {
        jdbc.update("""
                INSERT INTO transfer_schema.retail_transfer
                    (transfer_id, transaction_id, operation_type, source_account_id,
                     destination_account_id, processing_branch_id, amount, currency,
                     status, ledger_journal_id, correlation_id, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                transfer.transferId(), transfer.transactionId(), transfer.operationType().name(),
                transfer.sourceAccountId(), transfer.destinationAccountId(),
                transfer.processingBranchId(), transfer.amount(), transfer.currency(),
                transfer.status().name(), transfer.ledgerJournalId(), transfer.correlationId(),
                Timestamp.from(transfer.createdAt()), Timestamp.from(transfer.updatedAt()));
    }

    public Optional<RetailTransferRecord> find(UUID transferId) {
        return jdbc.query("""
                SELECT transfer_id, transaction_id, operation_type, source_account_id,
                       destination_account_id, processing_branch_id, amount, currency,
                       status, ledger_journal_id, correlation_id, created_at, updated_at,
                       failure_code
                FROM transfer_schema.retail_transfer WHERE transfer_id = ?
                """, rs -> rs.next() ? Optional.of(map(rs)) : Optional.empty(), transferId);
    }

    @Override
    public List<RetailTransferRecord> findByActor(
            String actorSubject,
            UUID accountId,
            TransferStatus status,
            Instant from,
            Instant to,
            int offset,
            int limit) {
        List<Object> params = new ArrayList<>();
        String where = buildActorWhere(actorSubject, accountId, status, from, to, params);
        params.add(limit);
        params.add(offset);
        String sql = """
                SELECT rt.transfer_id, rt.transaction_id, rt.operation_type,
                       rt.source_account_id, rt.destination_account_id, rt.processing_branch_id,
                       rt.amount, rt.currency, rt.status, rt.ledger_journal_id,
                       rt.correlation_id, rt.created_at, rt.updated_at, rt.failure_code
                FROM transfer_schema.retail_transfer rt
                """ + where + """
                 ORDER BY rt.created_at DESC, rt.transfer_id DESC
                LIMIT ? OFFSET ?
                """;
        return jdbc.query(sql, (rs, rowNum) -> map(rs), params.toArray());
    }

    @Override
    public long countByActor(
            String actorSubject,
            UUID accountId,
            TransferStatus status,
            Instant from,
            Instant to) {
        List<Object> params = new ArrayList<>();
        String where = buildActorWhere(actorSubject, accountId, status, from, to, params);
        String sql = "SELECT count(*) FROM transfer_schema.retail_transfer rt " + where;
        Long count = jdbc.queryForObject(sql, Long.class, params.toArray());
        return count == null ? 0L : count;
    }

    @Override
    public List<RetailTransferRecord> findByActorIncludingDestinationAccount(
            String actorSubject,
            UUID ownedAccountId,
            TransferStatus status,
            Instant from,
            Instant to,
            int offset,
            int limit) {
        List<Object> params = new ArrayList<>();
        String where = buildIncomingOrActorWhere(actorSubject, ownedAccountId, status, from, to, params);
        params.add(limit);
        params.add(offset);
        String sql = """
                SELECT rt.transfer_id, rt.transaction_id, rt.operation_type,
                       rt.source_account_id, rt.destination_account_id,
                       rt.processing_branch_id, rt.amount, rt.currency,
                       rt.status, rt.ledger_journal_id, rt.failure_code,
                       rt.correlation_id, rt.created_at, rt.updated_at
                FROM transfer_schema.retail_transfer rt
                """ + where + " ORDER BY rt.created_at DESC, rt.transfer_id DESC LIMIT ? OFFSET ?";
        return jdbc.query(sql, (rs, rowNum) -> map(rs), params.toArray());
    }

    @Override
    public long countByActorIncludingDestinationAccount(
            String actorSubject,
            UUID ownedAccountId,
            TransferStatus status,
            Instant from,
            Instant to) {
        List<Object> params = new ArrayList<>();
        String where = buildIncomingOrActorWhere(actorSubject, ownedAccountId, status, from, to, params);
        String sql = "SELECT count(*) FROM transfer_schema.retail_transfer rt " + where;
        Long count = jdbc.queryForObject(sql, Long.class, params.toArray());
        return count == null ? 0L : count;
    }

    private String buildIncomingOrActorWhere(
            String actorSubject,
            UUID ownedAccountId,
            TransferStatus status,
            Instant from,
            Instant to,
            List<Object> params) {
        StringBuilder where = new StringBuilder("""
                WHERE (
                    rt.source_account_id = ?
                    OR rt.destination_account_id = ?
                    OR (
                        EXISTS (
                            SELECT 1
                            FROM transfer_schema.retail_transfer_idempotency i
                            WHERE i.transfer_id = rt.transfer_id
                              AND i.actor_subject = ?
                        )
                        AND (rt.source_account_id = ? OR rt.destination_account_id = ?)
                    )
                )
                """);
        params.add(ownedAccountId);
        params.add(ownedAccountId);
        params.add(actorSubject);
        params.add(ownedAccountId);
        params.add(ownedAccountId);
        if (status != null) {
            where.append(" AND rt.status = ?");
            params.add(status.name());
        }
        if (from != null) {
            where.append(" AND rt.created_at >= ?");
            params.add(Timestamp.from(from));
        }
        if (to != null) {
            where.append(" AND rt.created_at <= ?");
            params.add(Timestamp.from(to));
        }
        return where.toString();
    }

    private String buildActorWhere(
            String actorSubject,
            UUID accountId,
            TransferStatus status,
            Instant from,
            Instant to,
            List<Object> params) {
        StringBuilder where = new StringBuilder("""
                WHERE EXISTS (
                    SELECT 1
                    FROM transfer_schema.retail_transfer_idempotency i
                    WHERE i.transfer_id = rt.transfer_id
                      AND i.actor_subject = ?
                )
                """);
        params.add(actorSubject);
        if (accountId != null) {
            where.append(" AND (rt.source_account_id = ? OR rt.destination_account_id = ?)");
            params.add(accountId);
            params.add(accountId);
        }
        if (status != null) {
            where.append(" AND rt.status = ?");
            params.add(status.name());
        }
        if (from != null) {
            where.append(" AND rt.created_at >= ?");
            params.add(Timestamp.from(from));
        }
        if (to != null) {
            where.append(" AND rt.created_at <= ?");
            params.add(Timestamp.from(to));
        }
        return where.toString();
    }

    @Override
    public boolean isSubmittedBy(UUID transferId, String actorSubject) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM transfer_schema.retail_transfer_idempotency
                    WHERE transfer_id = ? AND actor_subject = ?
                )
                """, Boolean.class, transferId, actorSubject));
    }

    public void updateStatus(UUID transferId, TransferStatus status, UUID ledgerJournalId) {
        jdbc.update("""
                UPDATE transfer_schema.retail_transfer
                SET status = ?, ledger_journal_id = ?, failure_code = NULL, updated_at = ?
                WHERE transfer_id = ?
                """, status.name(), ledgerJournalId, Timestamp.from(Instant.now()), transferId);
    }

    @Override
    public boolean markFailed(UUID transferId, String failureCode) {
        return jdbc.update("""
                UPDATE transfer_schema.retail_transfer
                SET status = 'FAILED', ledger_journal_id = NULL, failure_code = ?, updated_at = ?
                WHERE transfer_id = ? AND status IN ('ACCEPTED', 'PROCESSING', 'UNKNOWN')
                """, failureCode, Timestamp.from(Instant.now()), transferId) == 1;
    }

    @Override
    public Optional<UUID> findActorUserId(UUID transferId) {
        return jdbc.query("""
                SELECT actor_user_id
                FROM transfer_schema.retail_transfer_idempotency
                WHERE transfer_id = ? AND actor_user_id IS NOT NULL
                ORDER BY created_at DESC
                LIMIT 1
                """, rs -> rs.next()
                        ? Optional.of(rs.getObject("actor_user_id", UUID.class))
                        : Optional.empty(),
                transferId);
    }

    @Override
    public void insertTransferFailedEvent(UUID eventId, UUID transferId, UUID transactionId,
                                          UUID recipientUserId, String failureCode,
                                          String correlationId, Instant occurredAt) {
        jdbc.update("""
                INSERT INTO transfer_schema.transfer_event_outbox
                    (event_id, aggregate_id, event_type, schema_version, payload,
                     occurred_at, status, attempt_count, next_attempt_at, created_at, updated_at)
                VALUES (?, ?, 'TransferFailed', 1,
                        jsonb_build_object(
                            'eventId', ?,
                            'eventType', 'TransferFailed',
                            'schemaVersion', 1,
                            'occurredAt', ?::text,
                            'transferId', ?,
                            'transactionId', ?,
                            'recipientUserId', ?,
                            'failureCode', ?,
                            'correlationId', ?
                        ),
                        ?, 'PENDING', 0, ?, ?, ?)
                ON CONFLICT (aggregate_id, event_type) DO NOTHING
                """, eventId, transferId, eventId, occurredAt.toString(), transferId,
                transactionId, recipientUserId, failureCode, correlationId,
                Timestamp.from(occurredAt), Timestamp.from(occurredAt),
                Timestamp.from(occurredAt), Timestamp.from(occurredAt));
    }

    @Override
    public void insertTransferSettledEvent(UUID eventId, UUID transferId, UUID transactionId,
                                           UUID recipientUserId, String correlationId,
                                           Instant occurredAt) {
        jdbc.update("""
                INSERT INTO transfer_schema.transfer_event_outbox
                    (event_id, aggregate_id, event_type, schema_version, payload,
                     occurred_at, status, attempt_count, next_attempt_at, created_at, updated_at)
                VALUES (?, ?, 'TransferSettled', 1,
                        jsonb_build_object(
                            'eventId', ?,
                            'eventType', 'TransferSettled',
                            'schemaVersion', 1,
                            'occurredAt', ?::text,
                            'transferId', ?,
                            'transactionId', ?,
                            'recipientUserId', ?,
                            'correlationId', ?
                        ),
                        ?, 'PENDING', 0, ?, ?, ?)
                ON CONFLICT (aggregate_id, event_type) DO NOTHING
                """, eventId, transferId, eventId, occurredAt.toString(), transferId,
                transactionId, recipientUserId, correlationId,
                Timestamp.from(occurredAt), Timestamp.from(occurredAt),
                Timestamp.from(occurredAt), Timestamp.from(occurredAt));
    }

    @Override
    public void insertP2pReceivedEvent(UUID eventId, UUID transferId, UUID transactionId,
                                       UUID recipientUserId, UUID sourceAccountId,
                                       UUID destinationAccountId, java.math.BigDecimal amount,
                                       String correlationId, Instant occurredAt) {
        jdbc.update("""
                INSERT INTO transfer_schema.transfer_event_outbox
                    (event_id, aggregate_id, event_type, schema_version, payload,
                     occurred_at, status, attempt_count, next_attempt_at, created_at, updated_at)
                VALUES (?, ?, 'P2PReceived', 1,
                        jsonb_build_object(
                            'eventId', ?,
                            'eventType', 'P2PReceived',
                            'schemaVersion', 1,
                            'occurredAt', ?::text,
                            'transferId', ?,
                            'transactionId', ?,
                            'recipientUserId', ?,
                            'sourceAccountId', ?,
                            'destinationAccountId', ?,
                            'amount', ?,
                            'correlationId', ?
                        ),
                        ?, 'PENDING', 0, ?, ?, ?)
                ON CONFLICT (aggregate_id, event_type) DO NOTHING
                """, eventId, transferId, eventId, occurredAt.toString(), transferId,
                transactionId, recipientUserId, sourceAccountId, destinationAccountId,
                amount, correlationId, Timestamp.from(occurredAt),
                Timestamp.from(occurredAt), Timestamp.from(occurredAt),
                Timestamp.from(occurredAt));
    }

    public void audit(UUID transferId, String actor, String action, String result,
                      String correlationId) {
        jdbc.update("""
                INSERT INTO transfer_schema.transfer_audit
                    (audit_id, transfer_id, actor_subject, action, result, correlation_id)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), transferId, actor, action, result, correlationId);
    }

    @Override
    public Optional<String> findIdempotencyKey(UUID transferId) {
        return jdbc.query("""
                SELECT idempotency_key
                FROM transfer_schema.retail_transfer_idempotency
                WHERE transfer_id = ?
                ORDER BY created_at DESC
                LIMIT 1
                """, rs -> rs.next()
                        ? Optional.of(rs.getString("idempotency_key"))
                        : Optional.empty(),
                transferId);
    }

    @Override
    public Optional<RetailIdempotencyRecord> findIdempotencyForUpdate(
            String key, String actor, String scope, String operation) {
        return jdbc.query("""
                SELECT transfer_id, payload_hash
                FROM transfer_schema.retail_transfer_idempotency
                WHERE idempotency_key = ? AND actor_subject = ?
                  AND business_scope = ? AND operation = ?
                FOR UPDATE SKIP LOCKED
                """, rs -> rs.next()
                        ? Optional.of(new RetailIdempotencyRecord(
                                UUID.fromString(rs.getString("transfer_id")),
                                rs.getString("payload_hash")))
                        : Optional.empty(),
                key, actor, scope, operation);
    }

    @Override
    public java.util.List<UUID> findUnknownTransfersOlderThan(java.time.Duration age) {
        return jdbc.query("""
                SELECT transfer_id FROM transfer_schema.retail_transfer
                WHERE status = 'UNKNOWN' AND updated_at < now() - ?::interval
                """,
                (rs, rowNum) -> rs.getObject("transfer_id", UUID.class),
                age.toSeconds() + " seconds");
    }

    private RetailTransferRecord map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new RetailTransferRecord(
                rs.getObject("transfer_id", UUID.class),
                rs.getObject("transaction_id", UUID.class),
                RetailTransferType.valueOf(rs.getString("operation_type")),
                rs.getObject("source_account_id", UUID.class),
                rs.getObject("destination_account_id", UUID.class),
                rs.getObject("processing_branch_id", UUID.class),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                TransferStatus.valueOf(rs.getString("status")),
                rs.getObject("ledger_journal_id", UUID.class),
                rs.getString("correlation_id"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getString("failure_code"));
    }
}
