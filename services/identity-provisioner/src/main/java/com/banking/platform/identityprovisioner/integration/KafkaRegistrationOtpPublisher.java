package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.OtpCipher;
import com.banking.platform.identityprovisioner.application.port.out.RegistrationOtpPublisher;
import com.banking.platform.identityprovisioner.application.port.out.SelfRegistrationRepository;
import com.banking.platform.identityprovisioner.application.port.out.SelfRegistrationRepository.OutboxRow;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional-outbox implementation of {@link RegistrationOtpPublisher}.
 *
 * <p>{@link #enqueueOtpEvent} writes an outbox row inside the caller's transaction.
 * A {@link Scheduled} poller sends one row per second to Kafka (FOR UPDATE SKIP LOCKED)
 * and marks it published — decoupling event delivery from the register transaction.
 *
 * <p>OTP is transmitted as AES-256-GCM cipher text; no plaintext OTP ever leaves
 * the provisioner process over Kafka.
 */
@Component
@ConditionalOnProperty(name = "provisioner.registration-otp.kafka.enabled",
        havingValue = "true", matchIfMissing = true)
@EnableScheduling
public class KafkaRegistrationOtpPublisher implements RegistrationOtpPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaRegistrationOtpPublisher.class);
    private static final long SEND_TIMEOUT_SECONDS = 5;

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final SelfRegistrationRepository selfRegRepository;
    private final ObjectMapper objectMapper;
    private final OtpCipher otpCipher;
    private final String topic;
    private final String keyId;
    private final boolean isDevKey;

    public KafkaRegistrationOtpPublisher(
            KafkaTemplate<String, String> kafkaTemplate,
            SelfRegistrationRepository selfRegRepository,
            ObjectMapper objectMapper,
            @Value("${provisioner.registration-otp.encryption-key:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=}")
            String encryptionKeyBase64,
            @Value("${provisioner.registration-otp.key-id:v1}") String keyId,
            @Value("${provisioner.registration-otp.kafka.topic:banking.user-registration.otp.v1}")
            String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.selfRegRepository = selfRegRepository;
        this.objectMapper = objectMapper;
        this.otpCipher = OtpCipher.fromBase64(encryptionKeyBase64);
        this.topic = topic;
        this.keyId = keyId;
        // Warn loudly when the well-known dev default key is in use
        this.isDevKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=".equals(encryptionKeyBase64);
        if (isDevKey) {
            log.warn("[PRODUCTION] REGISTRATION_OTP_ENCRYPTION_KEY is the insecure dev default. " +
                    "Set a real 32-byte AES-256 key via REGISTRATION_OTP_ENCRYPTION_KEY before production.");
        }
    }

    // ================================================================
    // PORT IMPLEMENTATION — called inside register/resend transaction
    // ================================================================

    @Override
    public void enqueueOtpEvent(UUID requestId, String recipientEmail, String otpCipherText,
                                 String keyId, Instant expiresAt, String correlationId) {
        try {
            Map<String, Object> event = buildEvent(requestId, recipientEmail, otpCipherText,
                    keyId, expiresAt, correlationId);
            String payload = objectMapper.writeValueAsString(event);
            selfRegRepository.insertOtpOutbox(UUID.randomUUID(), requestId, payload);
        } catch (Exception e) {
            log.error("Failed to enqueue OTP outbox row for requestId={}", requestId, e);
            throw new RuntimeException("Failed to enqueue registration OTP event", e);
        }
    }

    // ================================================================
    // SCHEDULED DISPATCHER — 1s fixed delay, dispatches one row at a time
    // ================================================================

    @Scheduled(fixedDelayString = "${provisioner.registration-otp.dispatch-delay-ms:1000}")
    @Transactional
    public void dispatchOutbox() {
        Optional<OutboxRow> rowOpt = selfRegRepository.claimNextOtpOutbox();
        if (rowOpt.isEmpty()) return;
        OutboxRow row = rowOpt.get();
        try {
            kafkaTemplate.send(topic, row.requestId().toString(), row.payloadJson())
                    .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            selfRegRepository.markOtpOutboxPublished(row.outboxId());
            log.info("Dispatched OTP outbox row outboxId={} requestId={}",
                    row.outboxId(), row.requestId());
        } catch (ExecutionException | TimeoutException e) {
            log.error("Failed to dispatch OTP outbox row outboxId={} requestId={}",
                    row.outboxId(), row.requestId(), e);
            // Row stays unpublished; next poll will retry (no limit — ops alert on backlog)
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ================================================================
    // HELPER — called by SelfRegistrationService.enqueueOtp(...)
    // ================================================================

    /** Encrypts the plaintext OTP and returns the cipher text (Base64Url AES-GCM). */
    public String encryptOtp(String otpCode) {
        return otpCipher.encrypt(otpCode);
    }

    public String currentKeyId() {
        return keyId;
    }

    private Map<String, Object> buildEvent(UUID requestId, String recipientEmail,
                                            String otpCipherText, String eventKeyId,
                                            Instant expiresAt, String correlationId) {
        var event = new LinkedHashMap<String, Object>();
        event.put("eventId", UUID.randomUUID().toString());
        event.put("eventType", "UserRegistrationOtp");
        event.put("schemaVersion", 2);
        event.put("occurredAt", Instant.now().toString());
        event.put("requestId", requestId.toString());
        event.put("recipientEmail", recipientEmail);
        event.put("otpCipher", otpCipherText);
        event.put("keyId", eventKeyId);
        event.put("expiresAt", expiresAt.toString());
        event.put("correlationId", correlationId);
        return event;
    }
}
