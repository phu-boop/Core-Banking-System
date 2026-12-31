package com.banking.platform.account.persistence;

import com.banking.platform.account.application.port.out.AccountLifecycleRepository;
import com.banking.platform.account.domain.AccountLifecycleAction;
import com.banking.platform.account.domain.AccountLifecycleRequestRecord;
import com.banking.platform.account.domain.AccountOpeningDecisionType;
import com.banking.platform.account.domain.AccountOpeningStatus;
import com.banking.platform.account.domain.AccountStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcAccountLifecycleRepository implements AccountLifecycleRepository {
    private static final String SELECT_COLUMNS = """
            request_id, account_id, party_id, branch_id, action, from_status, target_status,
            status, reason, initiator_user_id, initiator_actor,
            decided_by_user_id, decided_by_actor, decision, decision_reason, decided_at,
            correlation_id, created_at, updated_at
            """;

    private static final RowMapper<AccountLifecycleRequestRecord> ROW_MAPPER =
            JdbcAccountLifecycleRepository::mapRow;

    private final JdbcTemplate jdbcTemplate;

    public JdbcAccountLifecycleRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public AccountLifecycleRequestRecord insertRequest(AccountLifecycleRequestRecord record) {
        jdbcTemplate.update("""
                INSERT INTO account_schema.account_lifecycle_request (
                    request_id, account_id, party_id, branch_id, action, from_status, target_status,
                    status, reason, initiator_user_id, initiator_actor, correlation_id
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                record.requestId(),
                record.accountId(),
                record.partyId(),
                record.branchId(),
                record.action().name(),
                record.fromStatus().name(),
                record.targetStatus().name(),
                record.status().name(),
                record.reason(),
                record.initiatorUserId(),
                record.initiatorActor(),
                record.correlationId());
        return findById(record.requestId()).orElseThrow();
    }

    @Override
    public Optional<AccountLifecycleRequestRecord> findById(UUID requestId) {
        return jdbcTemplate.query(
                "SELECT " + SELECT_COLUMNS
                        + " FROM account_schema.account_lifecycle_request WHERE request_id = ?",
                ROW_MAPPER, requestId).stream().findFirst();
    }

    @Override
    public Optional<AccountLifecycleRequestRecord> lockForDecision(UUID requestId) {
        return jdbcTemplate.query(
                "SELECT " + SELECT_COLUMNS
                        + " FROM account_schema.account_lifecycle_request WHERE request_id = ? FOR UPDATE",
                ROW_MAPPER, requestId).stream().findFirst();
    }

    @Override
    public List<AccountLifecycleRequestRecord> listByBranch(
            UUID branchId, AccountOpeningStatus status, int offset, int limit) {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT ")
                .append(SELECT_COLUMNS)
                .append(" FROM account_schema.account_lifecycle_request WHERE branch_id = ?");
        params.add(branchId);
        if (status != null) {
            sql.append(" AND status = ?");
            params.add(status.name());
        }
        sql.append(" ORDER BY created_at DESC, request_id ASC LIMIT ? OFFSET ?");
        params.add(limit);
        params.add(offset);
        return jdbcTemplate.query(sql.toString(), ROW_MAPPER, params.toArray());
    }

    @Override
    public long countByBranch(UUID branchId, AccountOpeningStatus status) {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT count(*) FROM account_schema.account_lifecycle_request WHERE branch_id = ?");
        params.add(branchId);
        if (status != null) {
            sql.append(" AND status = ?");
            params.add(status.name());
        }
        Long total = jdbcTemplate.queryForObject(sql.toString(), Long.class, params.toArray());
        return total == null ? 0L : total;
    }

    @Override
    public int markCompleted(
            UUID requestId, UUID decidedByUserId, String decidedByActor, String reason) {
        return jdbcTemplate.update("""
                UPDATE account_schema.account_lifecycle_request
                SET status = 'COMPLETED',
                    decided_by_user_id = ?,
                    decided_by_actor = ?,
                    decision = 'APPROVE',
                    decision_reason = ?,
                    decided_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND status = 'PENDING_APPROVAL'
                """, decidedByUserId, decidedByActor, reason, requestId);
    }

    @Override
    public int markRejected(
            UUID requestId, UUID decidedByUserId, String decidedByActor, String reason) {
        return jdbcTemplate.update("""
                UPDATE account_schema.account_lifecycle_request
                SET status = 'REJECTED',
                    decided_by_user_id = ?,
                    decided_by_actor = ?,
                    decision = 'REJECT',
                    decision_reason = ?,
                    decided_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND status = 'PENDING_APPROVAL'
                """, decidedByUserId, decidedByActor, reason, requestId);
    }

    @Override
    public int insertIdempotencyReservation(
            String actor, String operation, String idempotencyKey, String payloadHash) {
        return jdbcTemplate.update("""
                INSERT INTO account_schema.account_lifecycle_idempotency_record
                    (actor, operation, idempotency_key, payload_hash)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (actor, operation, idempotency_key) DO NOTHING
                """, actor, operation, idempotencyKey, payloadHash);
    }

    @Override
    public Optional<IdempotencyRecord> findIdempotency(
            String actor, String operation, String idempotencyKey) {
        return jdbcTemplate.query("""
                SELECT payload_hash, response_body::text AS response_body
                FROM account_schema.account_lifecycle_idempotency_record
                WHERE actor = ? AND operation = ? AND idempotency_key = ?
                """,
                (rs, rowNum) -> new IdempotencyRecord(
                        rs.getString("payload_hash"),
                        rs.getString("response_body")),
                actor, operation, idempotencyKey).stream().findFirst();
    }

    @Override
    public void completeIdempotency(
            String actor, String operation, String idempotencyKey, String responseBody) {
        jdbcTemplate.update("""
                UPDATE account_schema.account_lifecycle_idempotency_record
                SET response_body = ?::jsonb
                WHERE actor = ? AND operation = ? AND idempotency_key = ?
                """, responseBody, actor, operation, idempotencyKey);
    }

    @Override
    public void appendAudit(
            UUID requestId, UUID accountId, UUID partyId, UUID branchId,
            String actor, UUID actorUserId, String action, String result, String correlationId) {
        jdbcTemplate.update("""
                INSERT INTO account_schema.account_lifecycle_audit (
                    audit_id, request_id, account_id, party_id, branch_id,
                    actor, actor_user_id, action, result, correlation_id
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), requestId, accountId, partyId, branchId,
                actor, actorUserId, action, result, correlationId);
    }

    private static AccountLifecycleRequestRecord mapRow(ResultSet rs, int rowNum) throws SQLException {
        String decision = rs.getString("decision");
        return new AccountLifecycleRequestRecord(
                rs.getObject("request_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getObject("party_id", UUID.class),
                rs.getObject("branch_id", UUID.class),
                AccountLifecycleAction.valueOf(rs.getString("action")),
                AccountStatus.valueOf(rs.getString("from_status")),
                AccountStatus.valueOf(rs.getString("target_status")),
                AccountOpeningStatus.valueOf(rs.getString("status")),
                rs.getString("reason"),
                rs.getObject("initiator_user_id", UUID.class),
                rs.getString("initiator_actor"),
                rs.getObject("decided_by_user_id", UUID.class),
                rs.getString("decided_by_actor"),
                decision == null ? null : AccountOpeningDecisionType.valueOf(decision),
                rs.getString("decision_reason"),
                rs.getObject("decided_at", OffsetDateTime.class),
                rs.getString("correlation_id"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }
}
