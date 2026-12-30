package com.banking.platform.identityprovisioner.domain;

import java.time.Instant;
import java.util.UUID;

public record SelfRegistrationResponse(
        UUID requestId,
        String status,
        String maskedEmail,
        Instant otpExpiresAt,
        Instant registrationExpiresAt
) {
}
