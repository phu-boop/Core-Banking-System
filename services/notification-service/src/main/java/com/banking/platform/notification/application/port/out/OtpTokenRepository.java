package com.banking.platform.notification.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for the OTP token lifecycle used by self-registration email verification.
 */
public interface OtpTokenRepository {

    /** Idempotency guard: returns true if the event was newly claimed, false if already seen. */
    boolean claimEvent(String eventId, String consumerName, String eventType);

    void insertOtpToken(UUID tokenId, UUID requestId, String recipientEmail,
                        String otpCodeHash, String salt, String plaintextOtpTemp,
                        Instant expiresAt);

    UUID insertEmailNotification(String notificationKey, String recipientEmail,
                                 String correlationId);

    void linkOtpTokenToNotification(UUID tokenId, UUID notificationId);

    /** Finds the OTP token linked to a notification record. */
    Optional<OtpTokenRecord> findByNotificationId(UUID notificationId);

    /** Clears the plaintext OTP after successful email delivery. */
    void clearPlaintextOtp(UUID tokenId);

    record OtpTokenRecord(
            UUID tokenId,
            UUID requestId,
            String recipientEmail,
            String otpCodeHash,
            String salt,
            String plaintextOtpTemp,
            Instant expiresAt,
            Instant redeemedAt,
            Instant emailSentAt) {
    }
}
