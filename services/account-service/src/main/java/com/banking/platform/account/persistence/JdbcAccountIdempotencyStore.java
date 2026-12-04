package com.banking.platform.account.persistence;

import com.banking.platform.account.application.port.out.AccountIdempotencyStore;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcAccountIdempotencyStore implements AccountIdempotencyStore {
    private final JdbcTemplate jdbcTemplate;

    public JdbcAccountIdempotencyStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public int insertReservation(String actor, String key, String payloadHash) {
        return jdbcTemplate.update("""
                INSERT INTO account_schema.account_idempotency_record
                    (actor, operation, idempotency_key, payload_hash)
                VALUES (?, 'ACCOUNT_CREATE', ?, ?)
                ON CONFLICT (actor, operation, idempotency_key) DO NOTHING
                """, actor, key, payloadHash);
    }

    @Override
    public Optional<Record> find(String actor, String key) {
        return jdbcTemplate.query("""
                SELECT payload_hash, response_body::text AS response_body
                FROM account_schema.account_idempotency_record
                WHERE actor = ? AND operation = 'ACCOUNT_CREATE' AND idempotency_key = ?
                """, (rs, rowNum) -> new Record(
                        rs.getString("payload_hash"), rs.getString("response_body")), actor, key)
                .stream()
                .findFirst();
    }

    @Override
    public void complete(String actor, String key, String responseBody) {
        int updated = jdbcTemplate.update("""
                UPDATE account_schema.account_idempotency_record
                SET response_body = ?::jsonb
                WHERE actor = ? AND operation = 'ACCOUNT_CREATE' AND idempotency_key = ?
                  AND response_body IS NULL
                """, responseBody, actor, key);
        if (updated != 1) {
            throw new IllegalStateException("Account idempotency reservation could not be completed");
        }
    }
}
