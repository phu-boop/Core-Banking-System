package com.banking.platform.identityprovisioner.persistence;

import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningRepository;
import com.banking.platform.identityprovisioner.domain.UserProvisioningRequest;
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
public class JdbcUserProvisioningRepository implements UserProvisioningRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public JdbcUserProvisioningRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public UserProvisioningRequest insert(UserProvisioningRequest r) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.user_provisioning_request (
                    request_id, request_type, status, branch_id, party_id,
                    target_user_id, keycloak_user_id, username, email,
                    first_name, last_name, kyc_reference, customer_request_reference,
                    initial_role_version_id, note, party_data,
                    initiator_user_id, initiator_actor,
                    payload_hash, correlation_id, created_at, updated_at
                ) VALUES (
                    ?, ?, ?, ?, ?,
                    ?, ?, ?, ?,
                    ?, ?, ?, ?,
                    ?, ?, CAST(? AS jsonb),
                    ?, ?,
                    ?, ?, ?, ?
                )
                """,
                r.requestId(), r.requestType(), r.status(), r.branchId(), r.partyId(),
                r.targetUserId(), r.keycloakUserId(), r.username(), r.email(),
                r.firstName(), r.lastName(), r.kycReference(), r.customerRequestReference(),
                r.initialRoleVersionId(), r.note(),
                r.partyDataJson(),
                r.initiatorUserId(), r.initiatorActor(),
                r.payloadHash(), r.correlationId(),
                Timestamp.from(r.createdAt()), Timestamp.from(r.updatedAt()));
        return findById(r.requestId(), false).orElseThrow();
    }

    @Override
    public Optional<UserProvisioningRequest> findById(UUID requestId, boolean forUpdate) {
        String lock = forUpdate ? " FOR UPDATE" : "";
        List<UserProvisioningRequest> rows = jdbcTemplate.query("""
                SELECT * FROM identity_schema.user_provisioning_request
                WHERE request_id = ?
                """ + lock,
                JdbcUserProvisioningRepository::mapRow, requestId);
        return rows.stream().findFirst();
    }

    @Override
    public Optional<UserProvisioningRequest> findByCustomerRequestReference(String ref) {
        List<UserProvisioningRequest> rows = jdbcTemplate.query("""
                SELECT * FROM identity_schema.user_provisioning_request
                WHERE customer_request_reference = ?
                """,
                JdbcUserProvisioningRepository::mapRow, ref);
        return rows.stream().findFirst();
    }

    @Override
    public Optional<UserProvisioningRequest> findByUsername(String username) {
        List<UserProvisioningRequest> rows = jdbcTemplate.query("""
                SELECT * FROM identity_schema.user_provisioning_request
                WHERE lower(username) = lower(?)
                """,
                JdbcUserProvisioningRepository::mapRow, username);
        return rows.stream().findFirst();
    }

    @Override
    public Optional<UserProvisioningRequest> findByEmail(String email) {
        List<UserProvisioningRequest> rows = jdbcTemplate.query("""
                SELECT * FROM identity_schema.user_provisioning_request
                WHERE lower(email) = lower(?)
                """,
                JdbcUserProvisioningRepository::mapRow, email);
        return rows.stream().findFirst();
    }

    @Override
    public void updateStatus(UUID requestId, String status) {
        jdbcTemplate.update("""
                UPDATE identity_schema.user_provisioning_request
                SET status = ?, updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, status, requestId);
    }

    @Override
    public void recordDecision(UUID requestId, String status, String decision,
                               String decisionReason, UUID decidedByUserId, String decidedByActor) {
        jdbcTemplate.update("""
                UPDATE identity_schema.user_provisioning_request
                SET status = ?, decision = ?, decision_reason = ?,
                    decided_by_user_id = ?, decided_by_actor = ?,
                    decided_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, status, decision, decisionReason, decidedByUserId, decidedByActor, requestId);
    }

    @Override
    public void setPartyId(UUID requestId, UUID partyId) {
        jdbcTemplate.update("""
                UPDATE identity_schema.user_provisioning_request
                SET party_id = ?, updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND party_id IS NULL
                """, partyId, requestId);
    }

    @Override
    public void setKeycloakUserId(UUID requestId, UUID keycloakUserId) {
        jdbcTemplate.update("""
                UPDATE identity_schema.user_provisioning_request
                SET keycloak_user_id = ?, updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND keycloak_user_id IS NULL
                """, keycloakUserId, requestId);
    }

    @Override
    public void recordApplied(UUID requestId, UUID appliedByUserId, String appliedByActor) {
        jdbcTemplate.update("""
                UPDATE identity_schema.user_provisioning_request
                SET status = 'READY_TO_ACTIVATE',
                    applied_by_user_id = ?, applied_by_actor = ?,
                    applied_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, appliedByUserId, appliedByActor, requestId);
    }

    @Override
    public void markPartial(UUID requestId) {
        jdbcTemplate.update("""
                UPDATE identity_schema.user_provisioning_request
                SET status = 'PARTIAL', updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND status NOT IN ('COMPLETED', 'REJECTED', 'CANCELLED')
                """, requestId);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void markPartialNewTransaction(UUID requestId) {
        jdbcTemplate.update("""
                UPDATE identity_schema.user_provisioning_request
                SET status = 'PARTIAL', updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND status NOT IN ('COMPLETED', 'REJECTED', 'CANCELLED')
                """, requestId);
    }

    @Override
    public void recordActivated(UUID requestId, UUID activatedByUserId, String activatedByActor,
                                String activationReference) {
        jdbcTemplate.update("""
                UPDATE identity_schema.user_provisioning_request
                SET status = 'COMPLETED',
                    activated_by_user_id = ?, activated_by_actor = ?,
                    activated_at = CURRENT_TIMESTAMP,
                    activation_reference = ?, updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, activatedByUserId, activatedByActor, activationReference, requestId);
    }

    @Override
    public List<UserProvisioningRequest> listByBranch(UUID branchId, String status,
                                                       int offset, int size) {
        if (status != null && !status.isBlank()) {
            return jdbcTemplate.query("""
                    SELECT * FROM identity_schema.user_provisioning_request
                    WHERE branch_id = ? AND status = ?
                    ORDER BY created_at DESC
                    LIMIT ? OFFSET ?
                    """,
                    JdbcUserProvisioningRepository::mapRow, branchId, status, size, offset);
        }
        return jdbcTemplate.query("""
                SELECT * FROM identity_schema.user_provisioning_request
                WHERE branch_id = ?
                ORDER BY created_at DESC
                LIMIT ? OFFSET ?
                """,
                JdbcUserProvisioningRepository::mapRow, branchId, size, offset);
    }

    @Override
    public long countByBranch(UUID branchId, String status) {
        Long count;
        if (status != null && !status.isBlank()) {
            count = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM identity_schema.user_provisioning_request
                    WHERE branch_id = ? AND status = ?
                    """, Long.class, branchId, status);
        } else {
            count = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM identity_schema.user_provisioning_request
                    WHERE branch_id = ?
                    """, Long.class, branchId);
        }
        return count == null ? 0L : count;
    }

    // ---- Idempotency ----

    @Override
    public Optional<IdempotencyRecord> findIdempotency(
            String actor, String operation, String idempotencyKey) {
        List<IdempotencyRecord> rows = jdbcTemplate.query("""
                SELECT actor, operation, idempotency_key, payload_hash,
                       response_body::text AS response_body
                FROM identity_schema.user_provisioning_idempotency_record
                WHERE actor = ? AND operation = ? AND idempotency_key = ?
                """,
                (rs, rowNum) -> new IdempotencyRecord(
                        rs.getString("actor"),
                        rs.getString("operation"),
                        rs.getString("idempotency_key"),
                        rs.getString("payload_hash"),
                        rs.getString("response_body")),
                actor, operation, idempotencyKey);
        return rows.stream().findFirst();
    }

    @Override
    public void insertIdempotency(IdempotencyRecord record) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.user_provisioning_idempotency_record
                    (actor, operation, idempotency_key, payload_hash, response_body)
                VALUES (?, ?, ?, ?, ?::jsonb)
                ON CONFLICT (actor, operation, idempotency_key) DO NOTHING
                """,
                record.actor(), record.operation(), record.idempotencyKey(),
                record.payloadHash(), record.responseBody());
    }

    @Override
    public boolean reserveIdempotency(IdempotencyRecord record) {
        int inserted = jdbcTemplate.update("""
                INSERT INTO identity_schema.user_provisioning_idempotency_record
                    (actor, operation, idempotency_key, payload_hash, response_body)
                VALUES (?, ?, ?, ?, '{}'::jsonb)
                ON CONFLICT (actor, operation, idempotency_key) DO NOTHING
                """,
                record.actor(), record.operation(), record.idempotencyKey(),
                record.payloadHash());
        return inserted == 1;
    }

    @Override
    public void completeIdempotency(IdempotencyRecord record) {
        jdbcTemplate.update("""
                UPDATE identity_schema.user_provisioning_idempotency_record
                SET response_body = ?::jsonb
                WHERE actor = ? AND operation = ? AND idempotency_key = ?
                  AND payload_hash = ?
                """,
                record.responseBody(), record.actor(), record.operation(),
                record.idempotencyKey(), record.payloadHash());
    }

    // ---- Steps ----

    @Override
    public void upsertStep(StepRecord step) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.user_provisioning_step
                    (step_id, request_id, step_name, step_status, external_id,
                     error_code, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (request_id, step_name)
                DO UPDATE SET
                    step_status = EXCLUDED.step_status,
                    external_id = COALESCE(EXCLUDED.external_id,
                                           identity_schema.user_provisioning_step.external_id),
                    error_code = EXCLUDED.error_code,
                    updated_at = CURRENT_TIMESTAMP
                """,
                step.stepId(), step.requestId(), step.stepName(), step.stepStatus(),
                step.externalId(), step.errorCode());
    }

    @Override
    public Optional<StepRecord> findStep(UUID requestId, String stepName) {
        List<StepRecord> rows = jdbcTemplate.query("""
                SELECT step_id, request_id, step_name, step_status, external_id, error_code
                FROM identity_schema.user_provisioning_step
                WHERE request_id = ? AND step_name = ?
                """,
                (rs, rowNum) -> new StepRecord(
                        rs.getObject("step_id", UUID.class),
                        rs.getObject("request_id", UUID.class),
                        rs.getString("step_name"),
                        rs.getString("step_status"),
                        rs.getString("external_id"),
                        rs.getString("error_code")),
                requestId, stepName);
        return rows.stream().findFirst();
    }

    // ---- Authorization grant check ----

    @Override
    public boolean hasGrant(UUID userId, String permission, UUID branchId) {
        // Mirrors Identity's FIND_GRANTS_SQL: a grant may come either from a direct
        // authorization_grant row or from an active role_assignment whose published
        // role version grants the permission. Only effective, active grants count.
        Integer count = jdbcTemplate.queryForObject("""
                SELECT count(*)
                FROM (
                    SELECT authorization_grant.permission AS permission,
                           authorization_grant.scope_type AS scope_type,
                           authorization_grant.scope_id AS scope_id
                    FROM identity_schema.authorization_grant
                    WHERE authorization_grant.user_id = ?
                      AND EXISTS (
                          SELECT 1
                          FROM identity_schema.permission_catalog
                          WHERE permission_catalog.permission_code =
                                authorization_grant.permission
                            AND permission_catalog.status = 'ACTIVE'
                      )
                    UNION
                    SELECT permission_catalog.permission_code AS permission,
                           role_assignment.scope_type AS scope_type,
                           role_assignment.scope_id AS scope_id
                    FROM identity_schema.role_assignment
                    JOIN identity_schema.user_identity
                      ON user_identity.user_id = role_assignment.user_id
                    JOIN identity_schema.role_version
                      ON role_version.role_version_id =
                         role_assignment.role_version_id
                    JOIN identity_schema.role_catalog
                      ON role_catalog.role_code = role_version.role_code
                    JOIN identity_schema.role_version_permission
                      ON role_version_permission.role_version_id =
                         role_version.role_version_id
                    JOIN identity_schema.permission_catalog
                      ON permission_catalog.permission_code =
                         role_version_permission.permission_code
                    WHERE role_assignment.user_id = ?
                      AND user_identity.status = 'ACTIVE'
                      AND role_assignment.status = 'ACTIVE'
                      AND role_assignment.valid_from <= CURRENT_TIMESTAMP
                      AND (role_assignment.expires_at IS NULL
                           OR CURRENT_TIMESTAMP < role_assignment.expires_at)
                      AND role_assignment.revoked_at IS NULL
                      AND role_version.status = 'PUBLISHED'
                      AND role_catalog.status = 'ACTIVE'
                      AND permission_catalog.status = 'ACTIVE'
                ) effective_grants
                WHERE permission = ?
                  AND scope_type = 'BRANCH'
                  AND scope_id = ?
                """, Integer.class, userId, userId, permission, branchId.toString());
        return count != null && count > 0;
    }

    // ---- Identity mapping ----

    @Override
    public UUID ensureIdentityMapping(UUID targetUserId, String issuer, String subject, UUID partyId) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.user_identity
                    (user_id, issuer, subject, party_id, status)
                VALUES (?, ?, ?, ?, 'ACTIVE')
                ON CONFLICT (issuer, subject) DO NOTHING
                """,
                targetUserId, issuer, subject, partyId);
        // Return the actual owner of (issuer, subject) — may differ if conflict
        return jdbcTemplate.queryForObject("""
                SELECT user_id FROM identity_schema.user_identity
                WHERE issuer = ? AND subject = ?
                """, UUID.class, issuer, subject);
    }

    // ---- Role assignment ----

    @Override
    public void insertInitialRoleAssignment(
            UUID targetUserId, UUID roleVersionId, UUID partyId, String assignedBy) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.role_assignment
                    (assignment_id, user_id, role_version_id, scope_type, scope_id,
                     status, assigned_by, assigned_at, valid_from, expires_at)
                VALUES (?, ?, ?, 'SELF', ?, 'ACTIVE', ?, CURRENT_TIMESTAMP,
                        CURRENT_TIMESTAMP, NULL)
                ON CONFLICT DO NOTHING
                """,
                UUID.randomUUID(), targetUserId, roleVersionId,
                partyId.toString(), assignedBy);
    }

    // ---- Audit ----

    @Override
    public void insertAudit(UUID requestId, UUID partyId, UUID branchId,
                            String actor, UUID actorUserId, String action,
                            String result, String correlationId) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.user_provisioning_audit
                    (audit_id, request_id, party_id, branch_id, actor, actor_user_id,
                     action, result, correlation_id, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """,
                UUID.randomUUID(), requestId, partyId, branchId,
                actor, actorUserId, action, result, correlationId);
    }

    // ---- Row mapper ----

    private static UserProvisioningRequest mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new UserProvisioningRequest(
                rs.getObject("request_id", UUID.class),
                rs.getString("request_type"),
                rs.getString("status"),
                rs.getObject("branch_id", UUID.class),
                rs.getObject("party_id", UUID.class),
                rs.getObject("target_user_id", UUID.class),
                rs.getObject("keycloak_user_id", UUID.class),
                rs.getString("username"),
                rs.getString("email"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getString("kyc_reference"),
                rs.getString("customer_request_reference"),
                rs.getObject("initial_role_version_id", UUID.class),
                rs.getString("note"),
                rs.getString("party_data"),
                rs.getObject("initiator_user_id", UUID.class),
                rs.getString("initiator_actor"),
                rs.getObject("decided_by_user_id", UUID.class),
                rs.getString("decided_by_actor"),
                rs.getString("decision"),
                rs.getString("decision_reason"),
                nullableInstant(rs.getTimestamp("decided_at")),
                rs.getObject("applied_by_user_id", UUID.class),
                rs.getString("applied_by_actor"),
                nullableInstant(rs.getTimestamp("applied_at")),
                rs.getObject("activated_by_user_id", UUID.class),
                rs.getString("activated_by_actor"),
                nullableInstant(rs.getTimestamp("activated_at")),
                rs.getString("activation_reference"),
                rs.getString("payload_hash"),
                rs.getString("correlation_id"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private static Instant nullableInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
