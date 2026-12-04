package com.banking.platform.identityprovisioner.persistence;

import com.banking.platform.identityprovisioner.application.port.out.RetailSeedStore;
import com.banking.platform.identityprovisioner.application.port.out.RetailSeedStore.RetailSeedRun;
import com.banking.platform.identityprovisioner.application.RetailSeedStateConflictException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcRetailSeedStore implements RetailSeedStore {
    private final JdbcTemplate jdbcTemplate;

    public JdbcRetailSeedStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public RetailSeedRun createOrLoad(
            UUID runId, String actorSubject, String idempotencyKey,
            String payloadHash, String reason, String ticketReference) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.retail_seed_run
                    (run_id, seed_code, actor_subject, idempotency_key, payload_hash,
                     reason, ticket_reference, status, identity_user_id)
                VALUES (?, 'DEMO-CUST-001', ?, ?, ?, ?, ?, 'PREPARING', ?)
                ON CONFLICT (actor_subject, idempotency_key) DO NOTHING
                """, runId, actorSubject, idempotencyKey, payloadHash,
                reason, ticketReference, UUID.randomUUID());
        return findByActorAndKey(actorSubject, idempotencyKey).orElseThrow();
    }

    @Override
    public Optional<RetailSeedRun> find(UUID runId) {
        return query("WHERE run_id = ?", runId);
    }

    @Override
    public void setParty(UUID runId, UUID partyId) {
        setImmutableStageValue("party_id", runId, partyId);
    }

    @Override
    public void setKeycloakUser(UUID runId, UUID keycloakUserId) {
        setImmutableStageValue("keycloak_user_id", runId, keycloakUserId);
    }

    @Override
    public void setAccount(UUID runId, UUID accountId) {
        setImmutableStageValue("account_id", runId, accountId);
    }

    @Override
    public void setRoleRequest(UUID runId, UUID requestId, String payloadHash, String status) {
        int updated = jdbcTemplate.update("""
                UPDATE identity_schema.retail_seed_run
                SET role_request_id = COALESCE(role_request_id, ?),
                    role_payload_hash = COALESCE(role_payload_hash, ?),
                    status = ?, last_error_code = NULL, updated_at = CURRENT_TIMESTAMP
                WHERE run_id = ?
                  AND (role_request_id IS NULL OR role_request_id = ?)
                  AND (role_payload_hash IS NULL OR role_payload_hash = ?)
                """, requestId, payloadHash, status, runId, requestId, payloadHash);
        if (updated != 1) {
            throw new RetailSeedStateConflictException();
        }
        requireRun(runId);
    }

    @Override
    public void setStatus(UUID runId, String status, String errorCode) {
        int updated = jdbcTemplate.update("""
                UPDATE identity_schema.retail_seed_run
                SET status = ?, last_error_code = ?, updated_at = CURRENT_TIMESTAMP
                WHERE run_id = ?
                """, status, errorCode, runId);
        if (updated != 1) {
            throw new RetailSeedStateConflictException();
        }
        requireRun(runId);
    }

    @Override
    public void ensureIdentityMapping(UUID userId, String issuer, String subject, UUID partyId) {
        jdbcTemplate.update("""
                INSERT INTO identity_schema.user_identity
                    (user_id, issuer, subject, party_id, status)
                VALUES (?, ?, ?, ?, 'ACTIVE')
                ON CONFLICT (issuer, subject) DO NOTHING
                """, userId, issuer, subject, partyId);
        List<IdentityMapping> mappings = jdbcTemplate.query("""
                SELECT user_id, party_id, status
                FROM identity_schema.user_identity
                WHERE issuer = ? AND subject = ?
                """, (rs, rowNum) -> new IdentityMapping(
                rs.getObject("user_id", UUID.class),
                rs.getObject("party_id", UUID.class),
                rs.getString("status")), issuer, subject);
        if (mappings.size() != 1
                || !userId.equals(mappings.getFirst().userId())
                || !partyId.equals(mappings.getFirst().partyId())
                || !"ACTIVE".equals(mappings.getFirst().status())) {
            throw new RetailSeedStateConflictException();
        }
    }

    @Override
    public boolean hasActiveRetailAssignment(UUID userId, UUID partyId, UUID roleVersionId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM identity_schema.role_assignment
                    WHERE user_id = ? AND role_version_id = ? AND scope_type = 'SELF'
                      AND scope_id = ? AND status = 'ACTIVE'
                      AND valid_from <= CURRENT_TIMESTAMP
                      AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)
                )
                """, Boolean.class, userId, roleVersionId, partyId.toString());
        return Boolean.TRUE.equals(exists);
    }

    private void setImmutableStageValue(String column, UUID runId, UUID value) {
        if (!List.of("party_id", "keycloak_user_id", "account_id").contains(column)) {
            throw new IllegalArgumentException("Unsupported seed stage field");
        }
        int updated = jdbcTemplate.update("""
                UPDATE identity_schema.retail_seed_run
                SET %s = COALESCE(%s, ?), status = 'PREPARING',
                    last_error_code = NULL, updated_at = CURRENT_TIMESTAMP
                WHERE run_id = ? AND (%s IS NULL OR %s = ?)
                """.formatted(column, column, column, column), value, runId, value);
        if (updated != 1) {
            throw new RetailSeedStateConflictException();
        }
        requireRun(runId);
    }

    private Optional<RetailSeedRun> findByActorAndKey(String actorSubject, String key) {
        return query("WHERE actor_subject = ? AND idempotency_key = ?", actorSubject, key);
    }

    private Optional<RetailSeedRun> query(String where, Object... args) {
        List<RetailSeedRun> runs = jdbcTemplate.query("""
                SELECT run_id, seed_code, actor_subject, idempotency_key, payload_hash,
                       reason, ticket_reference, status, identity_user_id, party_id,
                       keycloak_user_id, account_id, role_request_id, role_payload_hash,
                       last_error_code, created_at, updated_at
                FROM identity_schema.retail_seed_run
                """ + where, JdbcRetailSeedStore::mapRun, args);
        return runs.stream().findFirst();
    }

    private void requireRun(UUID runId) {
        if (find(runId).isEmpty()) {
            throw new IllegalStateException("Retail seed run was not found");
        }
    }

    private static RetailSeedRun mapRun(ResultSet rs, int rowNum) throws SQLException {
        return new RetailSeedRun(
                rs.getObject("run_id", UUID.class),
                rs.getString("seed_code"),
                rs.getString("actor_subject"),
                rs.getString("idempotency_key"),
                rs.getString("payload_hash"),
                rs.getString("reason"),
                rs.getString("ticket_reference"),
                rs.getString("status"),
                rs.getObject("identity_user_id", UUID.class),
                rs.getObject("party_id", UUID.class),
                rs.getObject("keycloak_user_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getObject("role_request_id", UUID.class),
                rs.getString("role_payload_hash"),
                rs.getString("last_error_code"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private record IdentityMapping(UUID userId, UUID partyId, String status) {}
}
