package com.banking.platform.identityprovisioner.domain;

import java.util.UUID;

public record OtpVerificationResponse(
        UUID requestId,
        String status,
        String username,
        String maskedEmail,
        boolean passwordSetupEmailSent
) {
}
