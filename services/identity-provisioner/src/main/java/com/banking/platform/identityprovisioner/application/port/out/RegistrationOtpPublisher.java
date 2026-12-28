package com.banking.platform.identityprovisioner.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface RegistrationOtpPublisher {
    void publishOtpEvent(UUID requestId, String recipientEmail, String otpCode,
                         Instant expiresAt, String correlationId);
}
