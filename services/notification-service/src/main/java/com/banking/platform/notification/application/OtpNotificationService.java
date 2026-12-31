package com.banking.platform.notification.application;

import com.banking.platform.notification.application.port.out.OtpTokenRepository;
import com.banking.platform.notification.domain.UserRegistrationOtpEvent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OtpNotificationService {

    private final OtpTokenRepository otpTokenRepository;
    private final NotificationService notificationService;

    public OtpNotificationService(OtpTokenRepository otpTokenRepository,
                                   NotificationService notificationService) {
        this.otpTokenRepository = otpTokenRepository;
        this.notificationService = notificationService;
    }

    @Transactional
    public boolean recordAndSendOtp(UserRegistrationOtpEvent event) {
        validate(event);

        // Idempotency: skip if already processed by this consumer
        boolean claimed = otpTokenRepository.claimEvent(
                event.eventId().toString(), "user-registration-otp-listener",
                event.eventType());
        if (!claimed) {
            return false;
        }

        // Derive the cipher value: v2 event carries otpCipher; v1 carries otpCode (legacy)
        String cipherOrLegacy = (event.schemaVersion() == 2 && event.otpCipher() != null)
                ? event.otpCipher()
                : event.otpCode();  // v1 fallback — plaintext; will be decrypted by identity
                                    // of content (SmtpAdapter uses it as the OTP directly in v1)

        // Hash for anti-replay / audit (we do not need the OTP plaintext here)
        String salt = UUID.randomUUID().toString().replace("-", "");
        String hash = hashContent(salt, cipherOrLegacy);

        // Upsert — supersedes previous token for the same requestId (resend)
        UUID tokenId = UUID.randomUUID();
        otpTokenRepository.upsertOtpToken(tokenId, event.requestId(),
                event.recipientEmail(), hash, salt, cipherOrLegacy, event.expiresAt());

        // Key each OTP delivery by eventId so resends create a fresh notification
        // and outbox row (duplicate Kafka delivery of the same event is already
        // deduplicated by claimEvent above).
        String notifKey = "registration-otp:" + event.requestId() + ":" + event.eventId();
        UUID notificationId = otpTokenRepository.insertEmailNotification(
                notifKey, event.recipientEmail(), event.correlationId());

        // Link token → notification
        otpTokenRepository.linkOtpTokenToNotification(tokenId, notificationId);

        // Enqueue for outbox delivery (even if already expired — adapter will mark FAILED
        // with OTP_TOKEN_EXPIRED so there is a delivery-attempt record; closes F-17)
        notificationService.deliver(notificationId);

        return true;
    }

    // Cleanup scheduler — clears cipher from long-expired tokens
    @Scheduled(fixedDelayString = "${notification.otp.cipher-cleanup-delay-ms:300000}")
    public void clearExpiredCiphers() {
        int cleared = otpTokenRepository.clearExpiredCiphers();
        // Logging omitted to avoid PII — metric counter would go here (Phase 6)
    }

    static String hashContent(String salt, String content) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    d.digest((salt + ":" + content).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private void validate(UserRegistrationOtpEvent event) {
        if (event == null
                || event.eventId() == null
                || !"UserRegistrationOtp".equals(event.eventType())
                || event.schemaVersion() < 1 || event.schemaVersion() > 2
                || event.occurredAt() == null
                || event.requestId() == null
                || event.recipientEmail() == null || event.recipientEmail().isBlank()
                || event.expiresAt() == null
                || event.correlationId() == null || event.correlationId().isBlank()) {
            throw new IllegalArgumentException("Invalid UserRegistrationOtp event");
        }
        // v1 must have otpCode; v2 must have otpCipher
        if (event.schemaVersion() == 1 && (event.otpCode() == null || event.otpCode().isBlank())) {
            throw new IllegalArgumentException("Invalid UserRegistrationOtp v1 event: missing otpCode");
        }
        if (event.schemaVersion() == 2 && (event.otpCipher() == null || event.otpCipher().isBlank())) {
            throw new IllegalArgumentException("Invalid UserRegistrationOtp v2 event: missing otpCipher");
        }
        // Do NOT reject expired events — record and let the adapter mark FAILED (F-17 fix)
    }
}
