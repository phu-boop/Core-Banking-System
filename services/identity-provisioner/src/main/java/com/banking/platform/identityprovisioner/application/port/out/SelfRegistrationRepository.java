package com.banking.platform.identityprovisioner.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for self-registration workflow persistence:
 * idempotency, rate limiting, OTP lifecycle, and identity mapping.
 */
public interface SelfRegistrationRepository {

    // ================================================================
    // IDEMPOTENCY
    // ================================================================

    Optional<IdempotencyRecord> findIdempotency(String actor, String operation, String key);

    void insertIdempotency(String actor, String operation, String key,
                           String payloadHash, String responseBody);

    // ================================================================
    // RATE LIMITING
    // ================================================================

    void recordRateLimitAttempt(String ipAddress, int windowMinutes);

    int countRateLimitAttempts(String ipAddress, int windowMinutes);

    // ================================================================
    // OTP LIFECYCLE
    // ================================================================

    void storeOtp(UUID requestId, String otpCodeHash, String salt, Instant expiresAt);

    Optional<OtpData> findOtpData(UUID requestId);

    int incrementOtpAttemptCount(UUID requestId);

    /** Redeem the OTP exactly once. Returns false when it was already redeemed. */
    boolean markOtpRedeemed(UUID requestId);

    // ================================================================
    // IDENTITY MAPPING
    // ================================================================

    void insertIdentityMapping(UUID userId, String issuerUri, String keycloakSubject,
                               UUID partyId, String status);

    UUID findKeycloakUserId(UUID requestId);

    // ================================================================
    // RECORDS
    // ================================================================

    record IdempotencyRecord(String payloadHash, String responseBody) {}

    record OtpData(String otpCodeHash, String salt, Instant expiresAt,
                   Instant redeemedAt, int attemptCount) {}
}
