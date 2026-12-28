package com.banking.platform.notification.application;

import com.banking.platform.notification.application.port.out.OtpTokenRepository;
import com.banking.platform.notification.domain.UserRegistrationOtpEvent;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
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

        // Hash OTP with a random salt for storage
        String salt = UUID.randomUUID().toString().replace("-", "");
        String hash = hashOtp(salt, event.otpCode());

        // Insert OTP token record (plaintext stored temporarily for email delivery)
        UUID tokenId = UUID.randomUUID();
        otpTokenRepository.insertOtpToken(tokenId, event.requestId(),
                event.recipientEmail(), hash, salt, event.otpCode(), event.expiresAt());

        // Insert notification record (channel=EMAIL, routed via outbox dispatcher)
        String notifKey = "registration-otp:" + event.requestId();
        UUID notificationId = otpTokenRepository.insertEmailNotification(
                notifKey, event.recipientEmail(), event.correlationId());

        // Link OTP token to notification
        otpTokenRepository.linkOtpTokenToNotification(tokenId, notificationId);

        // Enqueue for outbox delivery
        notificationService.deliver(notificationId);

        return true;
    }

    public static String hashOtp(String salt, String otpCode) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] input = (salt + ":" + otpCode).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            byte[] hashBytes = digest.digest(input);
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private void validate(UserRegistrationOtpEvent event) {
        if (event == null
                || event.eventId() == null
                || !"UserRegistrationOtp".equals(event.eventType())
                || event.schemaVersion() != 1
                || event.occurredAt() == null
                || event.requestId() == null
                || event.recipientEmail() == null || event.recipientEmail().isBlank()
                || event.otpCode() == null || event.otpCode().isBlank()
                || event.expiresAt() == null
                || event.correlationId() == null || event.correlationId().isBlank()) {
            throw new IllegalArgumentException("Invalid UserRegistrationOtp event");
        }
        if (event.expiresAt().isBefore(Instant.now())) {
            throw new IllegalArgumentException("UserRegistrationOtp event already expired");
        }
    }
}
