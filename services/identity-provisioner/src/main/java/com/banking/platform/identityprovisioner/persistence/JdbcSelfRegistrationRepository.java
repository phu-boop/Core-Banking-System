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

    public Optional<IdempotencyRecord> findIdempotency(String actor, String operation,
                                                        String key) {
        return jdbc.query("""
                SELECT payload_hash, response_body
                FROM identity_schema.user_provisioning_idempotency_record
                WHERE actor = ? AND operation = ? AND idempotency_key = ?
                """, (rs, row) -> new IdempotencyRecord(
                rs.getString("payload_hash"),
                rs.getString("response_body")),
                actor, operation, key).stream().findFirst();
    }

    public void insertIdempotency(String actor, String operation, String key,
                                   String payloadHash, String responseBody) {
        jdbc.update("""
                INSERT INTO identity_schema.user_provisioning_idempotency_record
                    (actor, operation, idempotency_key, payload_hash, response_body)
                VALUES (?, ?, ?, ?, ?::jsonb)
                ON CONFLICT (actor, operation, idempotency_key) DO NOTHING
                """, actor, operation, key, payloadHash, responseBody);
    }

    // ================================================================
    // RATE LIMITING
    // ================================================================

    public void recordRateLimitAttempt(String ipAddress, int windowMinutes) {
        Instant windowStart = Instant.now()
                .minusSeconds((Instant.now().getEpochSecond()
                        % (windowMinutes * 60L)));
        jdbc.update("""
                INSERT INTO identity_schema.self_registration_rate_limit
                    (ip_address, window_start, attempt_count)
                VALUES (?, ?, 1)
                ON CONFLICT (ip_address, window_start)
                DO UPDATE SET attempt_count = self_registration_rate_limit.attempt_count + 1
                """, ipAddress, Timestamp.from(windowStart));
    }

    public int countRateLimitAttempts(String ipAddress, int windowMinutes) {
        Instant windowStart = Instant.now()
                .minusSeconds(windowMinutes * 60L);
        Integer count = jdbc.queryForObject("""
                SELECT COALESCE(SUM(attempt_count), 0)
                FROM identity_schema.self_registration_rate_limit
                WHERE ip_address = ? AND window_start >= ?
                """, Integer.class, ipAddress, Timestamp.from(windowStart));
        return count != null ? count : 0;
    }

    // ================================================================
    // OTP LIFECYCLE
    // ================================================================

    public void storeOtp(UUID requestId, String otpCodeHash, String salt, Instant expiresAt) {
        jdbc.update("""
                UPDATE identity_schema.user_provisioning_request
                SET otp_code_hash = ?, otp_salt = ?, otp_expires_at = ?,
                    otp_attempt_count = 0, updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, otpCodeHash, salt, Timestamp.from(expiresAt), requestId);
    }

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
    public int incrementOtpAttemptCount(UUID requestId) {
        jdbc.update("""
                UPDATE identity_schema.user_provisioning_request
                SET otp_attempt_count = otp_attempt_count + 1,
                    updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, requestId);
        Integer count = jdbc.queryForObject("""
                SELECT otp_attempt_count FROM identity_schema.user_provisioning_request
                WHERE request_id = ?
                """, Integer.class, requestId);
        return count != null ? count : 1;
    }

    public void markOtpRedeemed(UUID requestId) {
        jdbc.update("""
                UPDATE identity_schema.user_provisioning_request
                SET otp_redeemed_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, requestId);
    }

    // ================================================================
    // IDENTITY MAPPING
    // ================================================================

    public void insertIdentityMapping(UUID userId, String issuerUri, String keycloakSubject,
                                       UUID partyId, String status) {
        jdbc.update("""
                INSERT INTO identity_schema.user_identity
                    (user_id, issuer, subject, party_id, status)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (issuer, subject) DO NOTHING
                """, userId, issuerUri, keycloakSubject, partyId, status);
    }

    public UUID findKeycloakUserId(UUID requestId) {
        return jdbc.queryForObject("""
                SELECT keycloak_user_id FROM identity_schema.user_provisioning_request
                WHERE request_id = ?
                """, UUID.class, requestId);
    }

    // ================================================================
    // RECORDS (delegated to port interface)
    // ================================================================
    // IdempotencyRecord and OtpData are defined in SelfRegistrationRepository
}
