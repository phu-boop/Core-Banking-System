package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.RegistrationOtpPublisher;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stub OTP publisher used when Kafka is disabled (provisioner.registration-otp.kafka.enabled=false).
 * Logs the OTP to WARN level for local development without Kafka.
 */
@Component
@ConditionalOnProperty(name = "provisioner.registration-otp.kafka.enabled", havingValue = "false")
public class StubRegistrationOtpPublisher implements RegistrationOtpPublisher {

    private static final Logger log = LoggerFactory.getLogger(StubRegistrationOtpPublisher.class);

    @Override
    public void publishOtpEvent(UUID requestId, String recipientEmail, String otpCode,
                                 Instant expiresAt, String correlationId) {
        log.warn("[STUB OTP PUBLISHER] requestId={} email={} otp={} expiresAt={} — " +
                "configure provisioner.registration-otp.kafka.enabled=true for real delivery",
                requestId, recipientEmail, otpCode, expiresAt);
    }
}
