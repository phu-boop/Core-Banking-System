package com.banking.platform.notification.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for the OTP token lifecycle used by self-registration email verification.
 * V8 migration replaces plaintext_otp_temp with otp_cipher_temp.
 */
public interface OtpTokenRepository {

    /** Idempotency guard: returns true if the event was newly claimed, false if already seen. */
    boolean claimEvent(String eventId, String consumerName, String eventType);

    /**
     * Upserts an OTP token row. When a row for the same requestId already exists
     * (resend), all mutable columns are reset so the previous cipher is superseded.
     */
    void upsertOtpToken(UUID tokenId, UUID requestId, String recipientEmail,
                        String otpCodeHash, String salt, String otpCipherTemp,
                        Instant expiresAt);

    UUID insertEmailNotification(String notificationKey, String recipientEmail,
                                 String correlationId);

    void linkOtpTokenToNotification(UUID tokenId, UUID notificationId);

    /** Finds the OTP token linked to a notification record. */
    Optional<OtpTokenRecord> findByNotificationId(UUID notificationId);

    /**
     * Clears the cipher column and records email_sent_at.
     * Must be called on EVERY terminal adapter outcome (delivered OR any failure).
     */
    void clearCipherTemp(UUID tokenId);

    /** Clears cipher for all tokens that expired more than 1 hour ago. */
    int clearExpiredCiphers();

    record OtpTokenRecord(
            UUID tokenId,
            UUID requestId,
            String recipientEmail,
            String otpCodeHash,
            String salt,
            String otpCipherTemp,
            Instant expiresAt,
            Instant redeemedAt,
            Instant emailSentAt) {
    }
}
