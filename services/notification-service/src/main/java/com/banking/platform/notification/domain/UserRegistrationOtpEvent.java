package com.banking.platform.notification.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Kafka event published by identity-provisioner when a self-registration OTP must be emailed.
 *
 * <p>PRODUCTION-GAP: The otpCode field is transmitted in plaintext in the Kafka message.
 * This is acceptable for a local/internal broker where the Kafka topic is not externally
 * accessible. Before production, encrypt the OTP or transmit only a token reference and
 * have notification-service call back to retrieve the plaintext securely.
 */
public record UserRegistrationOtpEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        UUID requestId,
        String recipientEmail,
        String otpCode,
        Instant expiresAt,
        String correlationId) {
}
