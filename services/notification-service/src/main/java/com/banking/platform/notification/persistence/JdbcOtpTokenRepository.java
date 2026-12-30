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
    public void upsertOtpToken(UUID tokenId, UUID requestId, String recipientEmail,
                                String otpCodeHash, String salt, String otpCipherTemp,
                                Instant expiresAt) {
        // ON CONFLICT (request_id): supersede existing token (resend scenario)
        // token_id is updated to the new value so findByNotificationId uses the latest
        jdbc.update("""
                INSERT INTO notification_schema.otp_tokens
                    (token_id, request_id, recipient_email, otp_code_hash, salt,
                     otp_cipher_temp, expires_at, redeemed_at, notification_id, email_sent_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, NULL, NULL, NULL)
                ON CONFLICT (request_id) DO UPDATE
                    SET token_id         = EXCLUDED.token_id,
                        recipient_email  = EXCLUDED.recipient_email,
                        otp_code_hash    = EXCLUDED.otp_code_hash,
                        salt             = EXCLUDED.salt,
                        otp_cipher_temp  = EXCLUDED.otp_cipher_temp,
                        expires_at       = EXCLUDED.expires_at,
                        redeemed_at      = NULL,
                        notification_id  = NULL,
                        email_sent_at    = NULL,
                        created_at       = CURRENT_TIMESTAMP
                """, tokenId, requestId, recipientEmail, otpCodeHash, salt,
                otpCipherTemp, Timestamp.from(expiresAt));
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
                       otp_cipher_temp, expires_at, redeemed_at, email_sent_at
                FROM notification_schema.otp_tokens
                WHERE notification_id = ?
                """, (rs, row) -> new OtpTokenRecord(
                rs.getObject("token_id", UUID.class),
                rs.getObject("request_id", UUID.class),
                rs.getString("recipient_email"),
                rs.getString("otp_code_hash"),
                rs.getString("salt"),
                rs.getString("otp_cipher_temp"),
                rs.getTimestamp("expires_at").toInstant(),
                rs.getTimestamp("redeemed_at") == null ? null
                        : rs.getTimestamp("redeemed_at").toInstant(),
                rs.getTimestamp("email_sent_at") == null ? null
                        : rs.getTimestamp("email_sent_at").toInstant()),
                notificationId).stream().findFirst();
    }

    @Override
    public void clearCipherTemp(UUID tokenId) {
        jdbc.update("""
                UPDATE notification_schema.otp_tokens
                SET otp_cipher_temp = NULL, email_sent_at = CURRENT_TIMESTAMP
                WHERE token_id = ?
                """, tokenId);
    }

    @Override
    public int clearExpiredCiphers() {
        return jdbc.update("""
                UPDATE notification_schema.otp_tokens
                SET otp_cipher_temp = NULL
                WHERE expires_at < CURRENT_TIMESTAMP - interval '1 hour'
                  AND otp_cipher_temp IS NOT NULL
                """);
    }
}
