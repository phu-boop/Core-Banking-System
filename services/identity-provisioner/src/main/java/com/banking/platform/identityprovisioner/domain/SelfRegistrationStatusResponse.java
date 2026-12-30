package com.banking.platform.identityprovisioner.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Masked self-registration status returned by
 * {@code GET /v1/user-provisioning/self-registration/{requestId}/status}.
 * Contains no username and no full email address (spec section 11).
 */
public record SelfRegistrationStatusResponse(
        UUID requestId,
        String status,
        String maskedEmail,
        Instant otpExpiresAt,
        int resendRemaining,
        Instant resendAvailableAt,
        boolean canResend
) {
}
