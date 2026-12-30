package com.banking.platform.identityprovisioner.persistence;

import com.banking.platform.identityprovisioner.application.port.out.SelfRegistrationRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcSelfRegistrationRepository implements SelfRegistrationRepository {

    private final JdbcTemplate jdbc;

    public JdbcSelfRegistrationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ================================================================
    // IDEMPOTENCY
    // ================================================================

    @Override
    public Optional<IdempotencyRecord> findIdempotency(String actor, String operation, String key) {
        return jdbc.query("""
                SELECT payload_hash, response_body
                FROM identity_schema.user_provisioning_idempotency_record
                WHERE actor = ? AND operation = ? AND idempotency_key = ?
                """, (rs, row) -> new IdempotencyRecord(
                rs.getString("payload_hash"),
                rs.getString("response_body")),
                actor, operation, key).stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insertIdempotencyRequiresNew(String actor, String operation, String key,
                                              String payloadHash, String responseBody) {
        insertIdempotencyInternal(actor, operation, key, payloadHash, responseBody);
    }

    @Override
    public void insertIdempotency(String actor, String operation, String key,
                                   String payloadHash, String responseBody) {
        insertIdempotencyInternal(actor, operation, key, payloadHash, responseBody);
    }

    private void insertIdempotencyInternal(String actor, String operation, String key,
                                            String payloadHash, String responseBody) {
        jdbc.update("""
                INSERT INTO identity_schema.user_provisioning_idempotency_record
                    (actor, operation, idempotency_key, payload_hash, response_body)
                VALUES (?, ?, ?, ?, ?::jsonb)
                ON CONFLICT (actor, operation, idempotency_key) DO NOTHING
                """, actor, operation, key, payloadHash, responseBody);
    }

    // ================================================================
    // RATE LIMITING v2
    // ================================================================

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRateLimitV2RequiresNew(String kind, String keyValue, long windowSeconds) {
        Instant now = Instant.now();
        long epochSec = now.getEpochSecond();
        Instant windowStart = Instant.ofEpochSecond(epochSec - (epochSec % windowSeconds));
        jdbc.update("""
                INSERT INTO identity_schema.self_registration_rate_limit_v2
                    (kind, key_value, window_start, attempt_count)
                VALUES (?, ?, ?, 1)
                ON CONFLICT (kind, key_value, window_start)
                DO UPDATE SET attempt_count =
                    self_registration_rate_limit_v2.attempt_count + 1
                """, kind, keyValue, Timestamp.from(windowStart));
    }

    @Override
    public int countRateLimitV2(String kind, String keyValue, long windowSeconds) {
        Instant now = Instant.now();
        long epochSec = now.getEpochSecond();
        Instant windowStart = Instant.ofEpochSecond(epochSec - (epochSec % windowSeconds));
        Integer count = jdbc.queryForObject("""
                SELECT COALESCE(SUM(attempt_count), 0)
                FROM identity_schema.self_registration_rate_limit_v2
                WHERE kind = ? AND key_value = ? AND window_start = ?
                """, Integer.class, kind, keyValue, Timestamp.from(windowStart));
        return count != null ? count : 0;
    }

    // ================================================================
    // OTP LIFECYCLE
    // ================================================================

    @Override
    public void storeOtp(UUID requestId, String otpCodeHash, String salt, Instant expiresAt) {
        jdbc.update("""
                UPDATE identity_schema.user_provisioning_request
                SET otp_code_hash = ?, otp_salt = ?, otp_expires_at = ?,
                    otp_attempt_count = 0, otp_redeemed_at = NULL,
                    otp_status = 'PENDING', updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, otpCodeHash, salt, Timestamp.from(expiresAt), requestId);
    }

    @Override
    public Optional<OtpData> findOtpData(UUID requestId) {
        return jdbc.query("""
                SELECT otp_code_hash, otp_salt, otp_expires_at, otp_redeemed_at,
                       otp_attempt_count
                FROM identity_schema.user_provisioning_request
                WHERE request_id = ?
                """, (rs, row) -> new OtpData(
                rs.getString("otp_code_hash"),
                rs.getString("otp_salt"),
                rs.getTimestamp("otp_expires_at").toInstant(),
                rs.getTimestamp("otp_redeemed_at") == null ? null
                        : rs.getTimestamp("otp_redeemed_at").toInstant(),
                rs.getInt("otp_attempt_count")),
                requestId).stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int incrementAndGetOtpAttemptCount(UUID requestId) {
        // Single atomic UPDATE + RETURNING avoids the separate SELECT read-back race
        Integer count = jdbc.queryForObject("""
                UPDATE identity_schema.user_provisioning_request
                SET otp_attempt_count = otp_attempt_count + 1,
                    updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                RETURNING otp_attempt_count
                """, Integer.class, requestId);
        return count != null ? count : 1;
    }

    @Override
    public boolean markOtpRedeemed(UUID requestId) {
        int updated = jdbc.update("""
                UPDATE identity_schema.user_provisioning_request
                SET otp_redeemed_at = CURRENT_TIMESTAMP,
                    otp_status = 'VERIFIED',
                    updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND otp_redeemed_at IS NULL
                """, requestId);
        return updated > 0;
    }

    @Override
    public void updateOtpStatus(UUID requestId, String otpStatus) {
        jdbc.update("""
                UPDATE identity_schema.user_provisioning_request
                SET otp_status = ?, updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, otpStatus, requestId);
    }

    // ================================================================
    // RESEND
    // ================================================================

    @Override
    public void storeResendOtp(UUID requestId, String otpCodeHash, String salt,
                                Instant expiresAt, Instant resentAt) {
        jdbc.update("""
                UPDATE identity_schema.user_provisioning_request
                SET otp_code_hash = ?, otp_salt = ?, otp_expires_at = ?,
                    otp_attempt_count = 0, otp_redeemed_at = NULL,
                    otp_status = 'PENDING',
                    otp_resent_count = otp_resent_count + 1,
                    otp_resent_at = ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, otpCodeHash, salt, Timestamp.from(expiresAt),
                Timestamp.from(resentAt), requestId);
    }

    // ================================================================
    // OUTBOX
    // ================================================================

    @Override
    public void insertOtpOutbox(UUID outboxId, UUID requestId, String payloadJson) {
        jdbc.update("""
                INSERT INTO identity_schema.registration_otp_outbox
                    (outbox_id, request_id, payload)
                VALUES (?, ?, ?::jsonb)
                """, outboxId, requestId, payloadJson);
    }

    @Override
    public Optional<ResendStats> findResendStats(UUID requestId) {
        return jdbc.query("""
                SELECT otp_resent_count, otp_resent_at
                FROM identity_schema.user_provisioning_request
                WHERE request_id = ?
                """, (rs, row) -> new ResendStats(
                rs.getInt("otp_resent_count"),
                rs.getTimestamp("otp_resent_at") == null ? null
                        : rs.getTimestamp("otp_resent_at").toInstant()),
                requestId).stream().findFirst();
    }

    @Override
    public Optional<OutboxRow> claimNextOtpOutbox() {        return jdbc.query("""
                SELECT outbox_id, request_id, payload::text
                FROM identity_schema.registration_otp_outbox
                WHERE published_at IS NULL
                ORDER BY created_at
                LIMIT 1
                FOR UPDATE SKIP LOCKED
                """, (rs, row) -> new OutboxRow(
                rs.getObject("outbox_id", UUID.class),
                rs.getObject("request_id", UUID.class),
                rs.getString("payload"))).stream().findFirst();
    }

    @Override
    public void markOtpOutboxPublished(UUID outboxId) {
        jdbc.update("""
                UPDATE identity_schema.registration_otp_outbox
                SET published_at = CURRENT_TIMESTAMP
                WHERE outbox_id = ?
                """, outboxId);
    }

    // ================================================================
    // IDENTITY MAPPING
    // ================================================================

    @Override
    public UUID findKeycloakUserId(UUID requestId) {
        return jdbc.queryForObject("""
                SELECT keycloak_user_id FROM identity_schema.user_provisioning_request
                WHERE request_id = ?
                """, UUID.class, requestId);
    }

    // ================================================================
    // EXPIRY (reaper)
    // ================================================================

    @Override
    public int expireOverdueSelfRegistrations() {
        // The tombstone trigger runs BEFORE UPDATE and handles the username/email mutation
        return jdbc.update("""
                UPDATE identity_schema.user_provisioning_request
                SET status = 'EXPIRED', updated_at = CURRENT_TIMESTAMP
                WHERE request_type = 'SELF_REGISTRATION'
                  AND status IN ('PENDING_OTP_VERIFICATION', 'PARTIAL')
                  AND registration_expires_at < CURRENT_TIMESTAMP
                """);
    }
}
