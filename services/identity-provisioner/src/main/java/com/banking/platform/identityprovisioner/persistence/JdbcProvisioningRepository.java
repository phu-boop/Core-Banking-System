package com.banking.platform.identityprovisioner.persistence;

import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.AssignableRoleVersion;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.Assignment;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.AssignmentSummary;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.Operator;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.RoleVersion;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.StoredRequest;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.SubmissionResult;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.Target;
import com.banking.platform.identityprovisioner.domain.ProvisioningCommand;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcProvisioningRepository implements ProvisioningRepository {
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public JdbcProvisioningRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public Optional<Operator> findActiveOperator(String issuer, String subject) {
        List<Operator> rows = jdbcTemplate.query("""
                SELECT user_id, party_id
                FROM identity_schema.user_identity
                WHERE issuer = ? AND subject = ? AND status = 'ACTIVE'
                """, (rs, rowNum) -> new Operator(
                rs.getObject("user_id", UUID.class),
                rs.getObject("party_id", UUID.class)), issuer, subject);
        return rows.stream().findFirst();
    }

    public Optional<Target> findActiveTarget(UUID userId) {
        List<Target> rows = jdbcTemplate.query("""
                SELECT user_id, party_id, status
                FROM identity_schema.user_identity
                WHERE user_id = ?
                """, (rs, rowNum) -> new Target(
                rs.getObject("user_id", UUID.class),
                rs.getObject("party_id", UUID.class),
                rs.getString("status")), userId);
        return rows.stream().findFirst();
    }

    public Optional<RoleVersion> findAssignableRoleVersion(UUID roleVersionId) {
        List<RoleVersion> rows = jdbcTemplate.query("""
                SELECT rv.role_version_id, rv.role_code,
                       count(rvp.permission_code) AS permission_count,
                       count(*) FILTER (WHERE pc.status = 'ACTIVE') AS active_permission_count
                FROM identity_schema.role_version rv
                JOIN identity_schema.role_catalog rc
                  ON rc.role_code = rv.role_code
                LEFT JOIN identity_schema.role_version_permission rvp
                  ON rvp.role_version_id = rv.role_version_id
                LEFT JOIN identity_schema.permission_catalog pc
                  ON pc.permission_code = rvp.permission_code
                WHERE rv.role_version_id = ?
                  AND rv.status = 'PUBLISHED'
                  AND rc.status = 'ACTIVE'
                GROUP BY rv.role_version_id, rv.role_code
                """, (rs, rowNum) -> new RoleVersion(
                rs.getObject("role_version_id", UUID.class),
                rs.getString("role_code"),
                rs.getLong("permission_count"),
                rs.getLong("active_permission_count")), roleVersionId);
        return rows.stream().findFirst();
    }

    public List<AssignableRoleVersion> findAssignableRoleVersions() {
        return jdbcTemplate.query("""
                SELECT rv.role_version_id, rv.role_code, rc.display_name, rc.category,
                       rv.version, rv.status
                FROM identity_schema.role_version rv
                JOIN identity_schema.role_catalog rc
                  ON rc.role_code = rv.role_code
                LEFT JOIN identity_schema.role_version_permission rvp
                  ON rvp.role_version_id = rv.role_version_id
                LEFT JOIN identity_schema.permission_catalog pc
                  ON pc.permission_code = rvp.permission_code
                WHERE rv.status = 'PUBLISHED'
                  AND rc.status = 'ACTIVE'
                GROUP BY rv.role_version_id, rv.role_code, rc.display_name, rc.category,
                         rv.version, rv.status
                HAVING count(rvp.permission_code) > 0
                   AND count(rvp.permission_code) = count(*) FILTER (WHERE pc.status = 'ACTIVE')
                ORDER BY rv.role_code ASC, rv.version DESC
                """, (rs, rowNum) -> new AssignableRoleVersion(
                rs.getObject("role_version_id", UUID.class),
                rs.getString("role_code"),
                rs.getString("display_name"),
                rs.getString("category"),
                rs.getInt("version"),
                rs.getString("status")));
    }

    public Optional<Assignment> findActiveAssignment(UUID assignmentId, UUID targetUserId) {
        List<Assignment> rows = jdbcTemplate.query("""
                SELECT assignment_id, user_id, role_version_id, scope_type, scope_id,
                       status, valid_from, expires_at
                FROM identity_schema.role_assignment
                WHERE assignment_id = ? AND user_id = ? AND status = 'ACTIVE'
                """, (rs, rowNum) -> new Assignment(
                rs.getObject("assignment_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("role_version_id", UUID.class),
                rs.getString("scope_type"),
                rs.getString("scope_id"),
                rs.getString("status"),
                rs.getTimestamp("valid_from").toInstant(),
                nullableInstant(rs.getTimestamp("expires_at"))), assignmentId, targetUserId);
        return rows.stream().findFirst();
    }

    public Optional<StoredRequest> findByActorAndIdempotencyKey(
            String actorSubject, String idempotencyKey) {
        List<StoredRequest> rows = jdbcTemplate.query("""
                SELECT request_id, action_type, actor_subject, target_user_id,
                       payload_json::text AS payload_json, payload_hash, reason,
                       ticket_reference, status, submitted_at, correlation_id
                FROM identity_schema.provisioning_request
                WHERE actor_subject = ? AND idempotency_key = ?
                """, JdbcProvisioningRepository::mapRequest, actorSubject, idempotencyKey);
        return rows.stream().findFirst();
    }

    public Optional<StoredRequest> findRequest(UUID requestId, boolean forUpdate) {
        String lock = forUpdate ? " FOR UPDATE" : "";
        List<StoredRequest> rows = jdbcTemplate.query("""
                SELECT request_id, action_type, actor_subject, target_user_id,
                       payload_json::text AS payload_json, payload_hash, reason,
                       ticket_reference, status, submitted_at, correlation_id
                FROM identity_schema.provisioning_request
                WHERE request_id = ?
                """ + lock, JdbcProvisioningRepository::mapRequest, requestId);
        return rows.stream().findFirst();
    }

    public List<StoredRequest> listRequests(String status, int offset, int limit) {
        if (status != null && !status.isBlank()) {
            return jdbcTemplate.query("""
                    SELECT request_id, action_type, actor_subject, target_user_id,
                           payload_json::text AS payload_json, payload_hash, reason,
                           ticket_reference, status, submitted_at, correlation_id
                    FROM identity_schema.provisioning_request
                    WHERE status = ?
                    ORDER BY submitted_at DESC, request_id DESC
                    LIMIT ? OFFSET ?
                    """, JdbcProvisioningRepository::mapRequest, status.trim(), limit, offset);
        }
        return jdbcTemplate.query("""
                SELECT request_id, action_type, actor_subject, target_user_id,
                       payload_json::text AS payload_json, payload_hash, reason,
                       ticket_reference, status, submitted_at, correlation_id
                FROM identity_schema.provisioning_request
                ORDER BY submitted_at DESC, request_id DESC
                LIMIT ? OFFSET ?
                """, JdbcProvisioningRepository::mapRequest, limit, offset);
    }

    public long countRequests(String status) {
        Long count;
        if (status != null && !status.isBlank()) {
            count = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM identity_schema.provisioning_request
                    WHERE status = ?
                    """, Long.class, status.trim());
        } else {
            count = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM identity_schema.provisioning_request
                    """, Long.class);
        }
        return count == null ? 0L : count;
    }

    public List<AssignmentSummary> findActiveAssignmentsByUser(UUID targetUserId) {
        return jdbcTemplate.query("""
                SELECT ra.assignment_id, ra.user_id, ra.role_version_id,
                       rv.role_code, rv.version, ra.scope_type, ra.scope_id,
                       ra.status, ra.valid_from, ra.expires_at
                FROM identity_schema.role_assignment ra
                JOIN identity_schema.role_version rv
                  ON rv.role_version_id = ra.role_version_id
                WHERE ra.user_id = ? AND ra.status = 'ACTIVE'
                ORDER BY ra.assigned_at DESC, ra.assignment_id DESC
                """, (rs, rowNum) -> new AssignmentSummary(
                rs.getObject("assignment_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("role_version_id", UUID.class),
                rs.getString("role_code"),
                rs.getInt("version"),
                rs.getString("scope_type"),
                rs.getString("scope_id"),
                rs.getString("status"),
                rs.getTimestamp("valid_from").toInstant(),
                nullableInstant(rs.getTimestamp("expires_at"))), targetUserId);
    }

    public SubmissionResult insertRequest(
            UUID requestId,
            String idempotencyKey,
            String actorSubject,
            UUID targetUserId,
            String action,
            ProvisioningCommand command,
            String payloadHash,
            String correlationId) {
        Instant now = Instant.now();
        int inserted = jdbcTemplate.update("""
                INSERT INTO identity_schema.provisioning_request
                    (request_id, idempotency_key, actor_subject, target_user_id,
                     action_type, payload_json, payload_hash, reason,
                     ticket_reference, status, submitted_at, correlation_id)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?,
                        'PENDING_APPROVAL', ?, ?)
                ON CONFLICT (actor_subject, idempotency_key) DO NOTHING
                """, requestId, idempotencyKey, actorSubject, targetUserId, action,
                writeJson(command), payloadHash, command.reason().trim(),
                command.ticketReference().trim(), Timestamp.from(now), correlationId);
        StoredRequest request = findByActorAndIdempotencyKey(actorSubject, idempotencyKey)
                .orElseThrow();
        return new SubmissionResult(request, inserted == 1);
    }

    public int insertApproval(UUID approvalId, UUID requestId, String approverSubject,
                              UUID approverUserId, String payloadHash) {
        return jdbcTemplate.update("""
                INSERT INTO identity_schema.provisioning_approval
                    (approval_id, request_id, approver_subject, approver_user_id, payload_hash)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (request_id) DO NOTHING
                """, approvalId, requestId, approverSubject, approverUserId, payloadHash);
    }

    public Optional<UUID> findApproverUserId(UUID requestId) {
        List<UUID> rows = jdbcTemplate.query("""
                SELECT approver_user_id
                FROM identity_schema.provisioning_approval
                WHERE request_id = ?
                """, (rs, rowNum) -> rs.getObject("approver_user_id", UUID.class), requestId);
        return rows.stream().findFirst();
    }

    public void updateRequestStatus(UUID requestId, String status) {
        jdbcTemplate.update("""
                UPDATE identity_schema.provisioning_request
                SET status = ?
                WHERE request_id = ?
                """, status, requestId);
    }

    public void createOperation(UUID operationId, UUID requestId, String correlationId) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.provisioning_operation
                    (operation_id, request_id, status, started_at, correlation_id)
                VALUES (?, ?, 'APPLYING', CURRENT_TIMESTAMP, ?)
                """, operationId, requestId, correlationId);
    }

    public void completeOperation(UUID requestId) {
        jdbcTemplate.update("""
                UPDATE identity_schema.provisioning_operation
                SET status = 'COMPLETED', completed_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, requestId);
    }

    public UUID insertRoleAssignment(StoredRequest request, UUID actorUserId,
                                     ProvisioningCommand command) {
        UUID assignmentId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO identity_schema.role_assignment
                    (assignment_id, user_id, role_version_id, scope_type, scope_id,
                     status, assigned_by, assigned_at, valid_from, expires_at)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', ?, CURRENT_TIMESTAMP, ?, ?)
                """, assignmentId, request.targetUserId(), command.roleVersionId(),
                command.scopeType(), command.scopeId(), actorUserId.toString(),
                Timestamp.from(command.validFrom()),
                command.expiresAt() == null ? null : Timestamp.from(command.expiresAt()));
        return assignmentId;
    }

    public int revokeAssignment(StoredRequest request, UUID actorUserId,
                                ProvisioningCommand command) {
        return jdbcTemplate.update("""
                UPDATE identity_schema.role_assignment
                SET status = 'REVOKED', revoked_by = ?, revoked_at = CURRENT_TIMESTAMP,
                    revoke_reason = ?
                WHERE assignment_id = ? AND user_id = ? AND status = 'ACTIVE'
                """, actorUserId.toString(), command.reason().trim(),
                command.assignmentId(), request.targetUserId());
    }

    public void insertAudit(String actorSubject, String approverSubject,
                            UUID targetUserId, String action, String beforeState,
                            String afterState, String reason, String ticketReference,
                            String result, String correlationId) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.provisioning_audit
                    (audit_id, actor_subject, approver_subject, target_user_id,
                     action, before_state, after_state, reason, ticket_reference,
                     result, occurred_at, correlation_id)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, CURRENT_TIMESTAMP, ?)
                """, UUID.randomUUID(), actorSubject, approverSubject, targetUserId,
                action, beforeState, afterState, reason, ticketReference, result, correlationId);
    }

    public boolean isCompleted(UUID requestId) {
        Boolean completed = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM identity_schema.provisioning_request
                    WHERE request_id = ? AND status = 'COMPLETED'
                )
                """, Boolean.class, requestId);
        return Boolean.TRUE.equals(completed);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize provisioning request", exception);
        }
    }

    private static StoredRequest mapRequest(ResultSet rs, int rowNum) throws SQLException {
        return new StoredRequest(
                rs.getObject("request_id", UUID.class),
                rs.getString("action_type"),
                rs.getString("actor_subject"),
                rs.getObject("target_user_id", UUID.class),
                rs.getString("payload_json"),
                rs.getString("payload_hash"),
                rs.getString("reason"),
                rs.getString("ticket_reference"),
                rs.getString("status"),
                rs.getTimestamp("submitted_at").toInstant(),
                rs.getString("correlation_id"));
    }

    private static Instant nullableInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
