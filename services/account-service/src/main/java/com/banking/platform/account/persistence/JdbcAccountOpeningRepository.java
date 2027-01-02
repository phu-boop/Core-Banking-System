package com.banking.platform.account.persistence;

import com.banking.platform.account.application.port.out.AccountOpeningRepository;
import com.banking.platform.account.domain.AccountOpeningDecisionType;
import com.banking.platform.account.domain.AccountOpeningRequestRecord;
import com.banking.platform.account.domain.AccountOpeningStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcAccountOpeningRepository implements AccountOpeningRepository {
    private static final RowMapper<AccountOpeningRequestRecord> ROW_MAPPER =
            JdbcAccountOpeningRepository::mapRow;

    private final JdbcTemplate jdbcTemplate;

    public JdbcAccountOpeningRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public AccountOpeningRequestRecord insertRequest(AccountOpeningRequestRecord r) {
        jdbcTemplate.update("""
                INSERT INTO account_schema.account_opening_request (
                    request_id, party_id, branch_id, account_number, account_type, currency,
                    status, kyc_reference, customer_request_reference, note,
                    initiator_user_id, initiator_actor, correlation_id
                ) VALUES (?, ?, ?, ?, 'PAYMENT', 'VND', 'PENDING_APPROVAL', ?, ?, ?, ?, ?, ?)
                """,
                r.requestId(), r.partyId(), r.branchId(), r.accountNumber(),
                r.kycReference(), r.customerRequestReference(), r.note(),
                r.initiatorUserId(), r.initiatorActor(), r.correlationId());
        return findById(r.requestId()).orElseThrow();
    }

    @Override
    public Optional<AccountOpeningRequestRecord> findById(UUID requestId) {
        return jdbcTemplate.query("""
                SELECT * FROM account_schema.account_opening_request
                WHERE request_id = ?
                """, ROW_MAPPER, requestId).stream().findFirst();
    }

    @Override
    public Optional<AccountOpeningRequestRecord> lockForDecision(UUID requestId) {
        return jdbcTemplate.query("""
                SELECT * FROM account_schema.account_opening_request
                WHERE request_id = ?
                FOR UPDATE
                """, ROW_MAPPER, requestId).stream().findFirst();
    }

    @Override
    public List<AccountOpeningRequestRecord> listByBranch(
            UUID branchId, AccountOpeningStatus status, int offset, int size) {
        if (status != null) {
            return jdbcTemplate.query("""
                    SELECT * FROM account_schema.account_opening_request
                    WHERE branch_id = ? AND status = ?
                    ORDER BY created_at DESC, request_id
                    LIMIT ? OFFSET ?
                    """, ROW_MAPPER, branchId, status.name(), size, offset);
        }
        return jdbcTemplate.query("""
                SELECT * FROM account_schema.account_opening_request
                WHERE branch_id = ?
                ORDER BY created_at DESC, request_id
                LIMIT ? OFFSET ?
                """, ROW_MAPPER, branchId, size, offset);
    }

    @Override
    public long countByBranch(UUID branchId, AccountOpeningStatus status) {
        Long count;
        if (status != null) {
            count = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM account_schema.account_opening_request
                    WHERE branch_id = ? AND status = ?
                    """, Long.class, branchId, status.name());
        } else {
            count = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM account_schema.account_opening_request
                    WHERE branch_id = ?
                    """, Long.class, branchId);
        }
        return count == null ? 0L : count;
    }

    @Override
    public void markCompleted(UUID requestId, UUID decidedByUserId, String decidedByActor,
                              String reason, UUID accountId) {
        int updated = jdbcTemplate.update("""
                UPDATE account_schema.account_opening_request
                SET status = 'COMPLETED',
                    decision = 'APPROVE',
                    decided_by_user_id = ?,
                    decided_by_actor = ?,
                    decision_reason = ?,
                    decided_at = CURRENT_TIMESTAMP,
                    account_id = ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND status = 'PENDING_APPROVAL'
                """, decidedByUserId, decidedByActor, reason, accountId, requestId);
        if (updated != 1) {
            throw new IllegalStateException("Account opening request could not be completed");
        }
    }

    @Override
    public void markRejected(UUID requestId, UUID decidedByUserId, String decidedByActor, String reason) {
        int updated = jdbcTemplate.update("""
                UPDATE account_schema.account_opening_request
                SET status = 'REJECTED',
                    decision = 'REJECT',
                    decided_by_user_id = ?,
                    decided_by_actor = ?,
                    decision_reason = ?,
                    decided_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND status = 'PENDING_APPROVAL'
                """, decidedByUserId, decidedByActor, reason, requestId);
        if (updated != 1) {
            throw new IllegalStateException("Account opening request could not be rejected");
        }
    }

    @Override
    public void markCancelled(UUID requestId) {
        int updated = jdbcTemplate.update("""
                UPDATE account_schema.account_opening_request
                SET status = 'CANCELLED',
                    updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND status = 'PENDING_APPROVAL'
                """, requestId);
        if (updated != 1) {
            throw new IllegalStateException("Account opening request could not be cancelled");
        }
    }

    @Override
    public int insertIdempotencyReservation(String actor, String operation, String key, String payloadHash) {
        return jdbcTemplate.update("""
                INSERT INTO account_schema.account_opening_idempotency_record
                    (actor, operation, idempotency_key, payload_hash)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (actor, operation, idempotency_key) DO NOTHING
                """, actor, operation, key, payloadHash);
    }

    @Override
    public Optional<IdempotencyRecord> findIdempotency(String actor, String operation, String key) {
        return jdbcTemplate.query("""
                SELECT payload_hash, response_body::text AS response_body
                FROM account_schema.account_opening_idempotency_record
                WHERE actor = ? AND operation = ? AND idempotency_key = ?
                """, (rs, rowNum) -> new IdempotencyRecord(
                rs.getString("payload_hash"),
                rs.getString("response_body")), actor, operation, key)
                .stream()
                .findFirst();
    }

    @Override
    public void completeIdempotency(String actor, String operation, String key, String responseBody) {
        int updated = jdbcTemplate.update("""
                UPDATE account_schema.account_opening_idempotency_record
                SET response_body = ?::jsonb
                WHERE actor = ? AND operation = ? AND idempotency_key = ?
                  AND response_body IS NULL
                """, responseBody, actor, operation, key);
        if (updated != 1) {
            throw new IllegalStateException("Account opening idempotency reservation could not be completed");
        }
    }

    @Override
    public void recordAudit(UUID requestId, UUID partyId, UUID branchId, String actor,
                            UUID actorUserId, String action, String result, String correlationId) {
        jdbcTemplate.update("""
                INSERT INTO account_schema.account_opening_audit
                    (audit_id, request_id, party_id, branch_id, actor, actor_user_id,
                     action, result, correlation_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), requestId, partyId, branchId, actor, actorUserId,
                action, result, correlationId);
    }

    private static AccountOpeningRequestRecord mapRow(ResultSet rs, int rowNum) throws SQLException {
        String decisionRaw = rs.getString("decision");
        return new AccountOpeningRequestRecord(
                rs.getObject("request_id", UUID.class),
                rs.getObject("party_id", UUID.class),
                rs.getObject("branch_id", UUID.class),
                rs.getString("account_number"),
                rs.getString("account_type"),
                rs.getString("currency"),
                AccountOpeningStatus.valueOf(rs.getString("status")),
                rs.getString("kyc_reference"),
                rs.getString("customer_request_reference"),
                rs.getString("note"),
                rs.getObject("initiator_user_id", UUID.class),
                rs.getString("initiator_actor"),
                rs.getObject("decided_by_user_id", UUID.class),
                rs.getString("decided_by_actor"),
                decisionRaw == null ? null : AccountOpeningDecisionType.valueOf(decisionRaw),
                rs.getString("decision_reason"),
                rs.getObject("decided_at", OffsetDateTime.class),
                rs.getObject("account_id", UUID.class),
                rs.getString("correlation_id"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }
}
