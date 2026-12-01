package com.banking.platform.party.persistence;

import com.banking.platform.party.application.port.out.PartyIdempotencyRecord;
import com.banking.platform.party.application.port.out.PartyIdempotencyStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPartyIdempotencyStore implements PartyIdempotencyStore {
    private final JdbcTemplate jdbcTemplate;

    public JdbcPartyIdempotencyStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public int insertReservation(
            String actor,
            String operation,
            String businessScope,
            String idempotencyKey,
            String payloadHash,
            Instant expiresAt) {
        return jdbcTemplate.update("""
                INSERT INTO party_schema.idempotency_record
                    (actor, operation, business_scope, idempotency_key, payload_hash,
                     status_code, response_body, expires_at)
                VALUES (?, ?, ?, ?, ?, 202, '', ?)
                ON CONFLICT (actor, operation, business_scope, idempotency_key) DO NOTHING
                """, actor, operation, businessScope, idempotencyKey, payloadHash,
                Timestamp.from(expiresAt));
    }

    @Override
    public Optional<PartyIdempotencyRecord> find(
            String actor,
            String operation,
            String businessScope,
            String idempotencyKey) {
        return jdbcTemplate.query("""
                SELECT payload_hash, response_body, expires_at
                FROM party_schema.idempotency_record
                WHERE actor = ? AND operation = ?
                  AND business_scope = ? AND idempotency_key = ?
                """, (rs, rowNum) -> new PartyIdempotencyRecord(
                        rs.getString("payload_hash"),
                        rs.getString("response_body"),
                        rs.getTimestamp("expires_at").toInstant()),
                actor, operation, businessScope, idempotencyKey).stream().findFirst();
    }

    @Override
    public void refreshExpired(
            String actor,
            String operation,
            String businessScope,
            String idempotencyKey,
            String payloadHash,
            Instant expiresAt) {
        jdbcTemplate.update("""
                UPDATE party_schema.idempotency_record
                SET payload_hash = ?, response_body = '', status_code = 202,
                    expires_at = ?, created_at = CURRENT_TIMESTAMP
                WHERE actor = ? AND operation = ?
                  AND business_scope = ? AND idempotency_key = ?
                """, payloadHash, Timestamp.from(expiresAt),
                actor, operation, businessScope, idempotencyKey);
    }

    @Override
    public void complete(
            String actor,
            String operation,
            String businessScope,
            String idempotencyKey,
            String responseBody) {
        jdbcTemplate.update("""
                UPDATE party_schema.idempotency_record
                SET status_code = 201, response_body = ?
                WHERE actor = ? AND operation = ?
                  AND business_scope = ? AND idempotency_key = ?
                """, responseBody, actor, operation, businessScope, idempotencyKey);
    }
}
