package com.banking.platform.notification.persistence;

import com.banking.platform.notification.application.port.out.OtpTokenRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcOtpTokenRepository implements OtpTokenRepository {

    private final JdbcTemplate jdbc;

    public JdbcOtpTokenRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean claimEvent(String eventId, String consumerName, String eventType) {
        int inserted = jdbc.update("""
                INSERT INTO notification_schema.processed_events
                    (event_id, consumer_name, event_type)
                VALUES (?, ?, ?)
                ON CONFLICT (event_id, consumer_name) DO NOTHING
                """, eventId, consumerName, eventType);
        return inserted > 0;
    }

    @Override
    public void insertOtpToken(UUID tokenId, UUID requestId, String recipientEmail,
                                String otpCodeHash, String salt, String plaintextOtpTemp,
                                Instant expiresAt) {
        jdbc.update("""
                INSERT INTO notification_schema.otp_tokens
                    (token_id, request_id, recipient_email, otp_code_hash, salt,
                     plaintext_otp_temp, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, tokenId, requestId, recipientEmail, otpCodeHash, salt,
                plaintextOtpTemp, Timestamp.from(expiresAt));
    }

    @Override
    public UUID insertEmailNotification(String notificationKey, String recipientEmail,
                                        String correlationId) {
        Optional<UUID> existing = jdbc.query("""
                SELECT notification_id FROM notification_schema.notifications
                WHERE notification_key = ?
                """, (rs, row) -> rs.getObject("notification_id", UUID.class),
                notificationKey).stream().findFirst();
        if (existing.isPresent()) {
            return existing.get();
        }
        UUID notificationId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.notifications
                    (notification_id, notification_key, recipient_ref, template_code,
                     channel, correlation_id, status)
                VALUES (?, ?, ?, 'REGISTRATION_OTP', 'EMAIL', ?, 'REQUESTED')
                """, notificationId, notificationKey, recipientEmail, correlationId);
        return notificationId;
    }

    @Override
    public void linkOtpTokenToNotification(UUID tokenId, UUID notificationId) {
        jdbc.update("""
                UPDATE notification_schema.otp_tokens
                SET notification_id = ?
                WHERE token_id = ?
                """, notificationId, tokenId);
    }

    @Override
    public Optional<OtpTokenRecord> findByNotificationId(UUID notificationId) {
        return jdbc.query("""
                SELECT token_id, request_id, recipient_email, otp_code_hash, salt,
                       plaintext_otp_temp, expires_at, redeemed_at, email_sent_at
                FROM notification_schema.otp_tokens
                WHERE notification_id = ?
                """, (rs, row) -> new OtpTokenRecord(
                rs.getObject("token_id", UUID.class),
                rs.getObject("request_id", UUID.class),
                rs.getString("recipient_email"),
                rs.getString("otp_code_hash"),
                rs.getString("salt"),
                rs.getString("plaintext_otp_temp"),
                rs.getTimestamp("expires_at").toInstant(),
                rs.getTimestamp("redeemed_at") == null
                        ? null : rs.getTimestamp("redeemed_at").toInstant(),
                rs.getTimestamp("email_sent_at") == null
                        ? null : rs.getTimestamp("email_sent_at").toInstant()),
                notificationId).stream().findFirst();
    }

    @Override
    public void clearPlaintextOtp(UUID tokenId) {
        jdbc.update("""
                UPDATE notification_schema.otp_tokens
                SET plaintext_otp_temp = NULL, email_sent_at = CURRENT_TIMESTAMP
                WHERE token_id = ?
                """, tokenId);
    }
}
