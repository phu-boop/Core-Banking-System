package com.banking.platform.identityprovisioner.domain;

import java.time.Instant;
import java.util.UUID;

public record RegistrationStatusResponse(
        UUID requestId,
        String status,
        String maskedEmail,
        Instant otpExpiresAt,
        int resendRemaining,
        Instant resendAvailableAt,
        boolean canResend
) {
}
