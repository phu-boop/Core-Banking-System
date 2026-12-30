package com.banking.platform.identityprovisioner.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for self-registration workflow persistence:
 * idempotency, rate limiting, OTP lifecycle, outbox, and identity mapping.
 */
public interface SelfRegistrationRepository {

    // ================================================================
    // IDEMPOTENCY
    // ================================================================

    Optional<IdempotencyRecord> findIdempotency(String actor, String operation, String key);

    /** Writes idempotency in a NEW transaction so budget is consumed even if the
     *  outer transaction rolls back (rate-limit and register idempotency). */
    void insertIdempotencyRequiresNew(String actor, String operation, String key,
                                      String payloadHash, String responseBody);

    /** Writes idempotency in the current transaction (verify/resend). */
    void insertIdempotency(String actor, String operation, String key,
                           String payloadHash, String responseBody);

    // ================================================================
    // RATE LIMITING v2 (fixed-window, keyed by kind+value)
    // ================================================================

    /**
     * Records one attempt in the fixed window bucket for the given kind+key.
     * Always runs in a REQUIRES_NEW transaction so the counter persists even
     * when the outer register/resend transaction rolls back.
     */
    void recordRateLimitV2RequiresNew(String kind, String keyValue, long windowSeconds);

    int countRateLimitV2(String kind, String keyValue, long windowSeconds);

    // ================================================================
    // OTP LIFECYCLE
    // ================================================================

    void storeOtp(UUID requestId, String otpCodeHash, String salt, Instant expiresAt);

    Optional<OtpData> findOtpData(UUID requestId);

    /**
     * Atomically increments and returns the new attempt count using
     * UPDATE … RETURNING otp_attempt_count.
     */
    int incrementAndGetOtpAttemptCount(UUID requestId);

    /** Redeems the OTP exactly once. Returns false when already redeemed. */
    boolean markOtpRedeemed(UUID requestId);

    /** Updates otp_status column. */
    void updateOtpStatus(UUID requestId, String otpStatus);

    // ================================================================
    // RESEND
    // ================================================================

    void storeResendOtp(UUID requestId, String otpCodeHash, String salt, Instant expiresAt,
                        Instant resentAt);

    // ================================================================
    // OUTBOX
    // ================================================================

    void insertOtpOutbox(UUID outboxId, UUID requestId, String payloadJson);

    Optional<OutboxRow> claimNextOtpOutbox();

    void markOtpOutboxPublished(UUID outboxId);

    // ================================================================
    // IDENTITY MAPPING (now delegates to ensureIdentityMapping on UserProvisioningRepository)
    // ================================================================

    UUID findKeycloakUserId(UUID requestId);

    // ================================================================
    // EXPIRY (reaper)
    // ================================================================

    /** Marks overdue SELF_REGISTRATION rows EXPIRED and returns the count. */
    int expireOverdueSelfRegistrations();

    // ================================================================
    // RECORDS
    // ================================================================

    /** Resend count + last resend timestamp for a self-registration row. */
    Optional<ResendStats> findResendStats(UUID requestId);

    record ResendStats(int resentCount, java.time.Instant resentAt) {}

    record IdempotencyRecord(String payloadHash, String responseBody) {}

    record OtpData(String otpCodeHash, String salt, Instant expiresAt,
                   Instant redeemedAt, int attemptCount) {}

    record OutboxRow(UUID outboxId, UUID requestId, String payloadJson) {}
}
