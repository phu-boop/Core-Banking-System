package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.RegistrationOtpPublisher;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stub OTP publisher used when Kafka is disabled
 * ({@code provisioner.registration-otp.kafka.enabled=false}).
 * Logs a WARN to signal the missing delivery — does NOT log OTP or email (PII/secret).
 */
@Component
@ConditionalOnProperty(name = "provisioner.registration-otp.kafka.enabled", havingValue = "false")
public class StubRegistrationOtpPublisher implements RegistrationOtpPublisher {

    private static final Logger log = LoggerFactory.getLogger(StubRegistrationOtpPublisher.class);

    @Override
    public void enqueueOtpEvent(UUID requestId, String recipientEmail, String otpCipher,
                                 String keyId, Instant expiresAt, String correlationId) {
        // OTP cipher and recipient email are intentionally omitted from this log line.
        log.warn("[STUB OTP PUBLISHER] requestId={} expiresAt={} correlationId={} — "
                        + "configure provisioner.registration-otp.kafka.enabled=true for real delivery",
                requestId, expiresAt, correlationId);
    }
}
