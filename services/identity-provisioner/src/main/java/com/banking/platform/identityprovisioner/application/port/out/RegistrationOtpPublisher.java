package com.banking.platform.identityprovisioner.application.port.out;

import java.time.Instant;
import java.util.UUID;

/**
 * Port for enqueueing a registration OTP event.
 * Implementations write to the transactional outbox; a scheduled dispatcher
 * sends the event to Kafka asynchronously.
 */
public interface RegistrationOtpPublisher {
    /**
     * Enqueues an OTP delivery event in the outbox.
     *
     * @param requestId      self-registration request UUID
     * @param recipientEmail email address (never logged)
     * @param otpCipher      AES-256-GCM encrypted OTP (Base64Url) — no plaintext
     * @param keyId          encryption key identifier (e.g. "v1")
     * @param expiresAt      OTP expiry instant
     * @param correlationId  trace correlation identifier
     */
    void enqueueOtpEvent(UUID requestId, String recipientEmail, String otpCipher,
                         String keyId, Instant expiresAt, String correlationId);
}
