package com.banking.platform.notification.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Kafka event published by identity-provisioner when a self-registration OTP must be emailed.
 *
 * <p>Schema v2: {@code otpCipher} (AES-256-GCM Base64Url) replaces the plaintext
 * {@code otpCode} field. The consumer accepts both schemas during the rollout period:
 * when {@code schemaVersion == 1}, {@code otpCode} carries the plaintext (legacy);
 * when {@code schemaVersion == 2}, {@code otpCipher} carries the encrypted value and
 * {@code otpCode} is null.
 *
 * <p>PRODUCTION: once all provisioner instances have been upgraded to v2, remove the
 * legacy otpCode field and reject schemaVersion == 1 events.
 */
public record UserRegistrationOtpEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        UUID requestId,
        String recipientEmail,
        String otpCode,       // v1 only — null in v2
        String otpCipher,     // v2 only — null in v1
        String keyId,         // v2 only — null in v1
        Instant expiresAt,
        String correlationId) {
}
