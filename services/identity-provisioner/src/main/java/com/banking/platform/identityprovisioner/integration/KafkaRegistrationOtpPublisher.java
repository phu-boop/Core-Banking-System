package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.RegistrationOtpPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes UserRegistrationOtp events to Kafka for notification-service to consume.
 *
 * <p>PRODUCTION-GAP: OTP code transmitted as plaintext in Kafka message.
 * Acceptable for internal-only broker. Encrypt or use token reference before production.
 */
@Component
@ConditionalOnProperty(name = "provisioner.registration-otp.kafka.enabled",
        havingValue = "true", matchIfMissing = true)
public class KafkaRegistrationOtpPublisher implements RegistrationOtpPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaRegistrationOtpPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;

    public KafkaRegistrationOtpPublisher(
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper,
            @Value("${provisioner.registration-otp.kafka.topic:" +
                    "banking.user-registration.otp.v1}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    @Override
    public void publishOtpEvent(UUID requestId, String recipientEmail, String otpCode,
                                 Instant expiresAt, String correlationId) {
        try {
            var event = Map.of(
                    "eventId", UUID.randomUUID().toString(),
                    "eventType", "UserRegistrationOtp",
                    "schemaVersion", 1,
                    "occurredAt", Instant.now().toString(),
                    "requestId", requestId.toString(),
                    "recipientEmail", recipientEmail,
                    "otpCode", otpCode,          // PRODUCTION-GAP: plaintext OTP in Kafka
                    "expiresAt", expiresAt.toString(),
                    "correlationId", correlationId);
            String payload = objectMapper.writeValueAsString(event);
            kafkaTemplate.send(topic, requestId.toString(), payload);
            log.info("Published UserRegistrationOtp event for requestId {}", requestId);
        } catch (Exception e) {
            log.error("Failed to publish OTP event for requestId {}", requestId, e);
            throw new RuntimeException("Failed to publish registration OTP event", e);
        }
    }
}
