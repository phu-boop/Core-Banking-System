package com.banking.platform.notification.integration;

import com.banking.platform.notification.application.port.out.NotificationDeliveryPort;
import com.banking.platform.notification.application.port.out.OtpTokenRepository;
import com.banking.platform.notification.application.port.out.OtpTokenRepository.OtpTokenRecord;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationStatus;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * SMTP email delivery adapter, active when {@code spring.mail.host} is configured.
 * Handles EMAIL/REGISTRATION_OTP notifications; delegates all other combinations
 * to the mock adapter.
 */
@Component
@Primary
@ConditionalOnProperty(name = "notification.mail.enabled", havingValue = "true")
public class SmtpEmailDeliveryAdapter implements NotificationDeliveryPort {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailDeliveryAdapter.class);
    private static final DateTimeFormatter VN_TIME =
            DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final JavaMailSender mailSender;
    private final OtpTokenRepository otpTokenRepository;
    private final NotificationDeliveryPort mockFallback;
    private final String fromAddress;
    private final String otpSubject;

    public SmtpEmailDeliveryAdapter(
            JavaMailSender mailSender,
            OtpTokenRepository otpTokenRepository,
            @Qualifier("mockNotificationDeliveryAdapter") NotificationDeliveryPort mockFallback,
            @Value("${notification.mail.from:noreply@banking.local}") String fromAddress,
            @Value("${notification.mail.otp-subject:Mã xác nhận đăng ký}") String otpSubject) {
        this.mailSender = mailSender;
        this.otpTokenRepository = otpTokenRepository;
        this.mockFallback = mockFallback;
        this.fromAddress = fromAddress;
        this.otpSubject = otpSubject;
    }

    @Override
    public DeliveryResult deliver(NotificationRecord notification) {
        if ("EMAIL".equals(notification.channel())
                && "REGISTRATION_OTP".equals(notification.templateCode())) {
            return sendOtpEmail(notification);
        }
        return mockFallback.deliver(notification);
    }

    private DeliveryResult sendOtpEmail(NotificationRecord notification) {
        Optional<OtpTokenRecord> tokenOpt =
                otpTokenRepository.findByNotificationId(notification.notificationId());
        if (tokenOpt.isEmpty()) {
            log.warn("No OTP token found for notification {}", notification.notificationId());
            return new DeliveryResult(NotificationStatus.FAILED, null, "OTP_TOKEN_NOT_FOUND");
        }
        OtpTokenRecord token = tokenOpt.get();

        if (token.expiresAt().isBefore(Instant.now())) {
            log.warn("OTP token expired for notification {}", notification.notificationId());
            return new DeliveryResult(NotificationStatus.FAILED, null, "OTP_TOKEN_EXPIRED");
        }

        if (token.plaintextOtpTemp() == null) {
            log.warn("OTP plaintext already cleared for notification {} (already sent?)",
                    notification.notificationId());
            // Idempotent: if email was already sent successfully, treat as delivered
            if (token.emailSentAt() != null) {
                return new DeliveryResult(NotificationStatus.DELIVERED,
                        "already-sent-" + token.tokenId(), null);
            }
            return new DeliveryResult(NotificationStatus.FAILED, null, "OTP_PLAINTEXT_CLEARED");
        }

        String htmlBody = buildOtpEmailHtml(token.plaintextOtpTemp(), token.expiresAt());
        try {
            sendMimeMessage(token.recipientEmail(), otpSubject, htmlBody);
        } catch (Exception e) {
            log.error("Failed to send OTP email to {} for notification {}",
                    token.recipientEmail(), notification.notificationId(), e);
            return new DeliveryResult(NotificationStatus.FAILED, null, "SMTP_SEND_FAILED");
        }

        // Clear plaintext after successful send
        otpTokenRepository.clearPlaintextOtp(token.tokenId());
        log.info("OTP email sent for notification {}, requestId {}",
                notification.notificationId(), token.requestId());
        return new DeliveryResult(NotificationStatus.DELIVERED,
                "smtp-" + token.tokenId(), null);
    }

    private void sendMimeMessage(String to, String subject, String htmlBody) throws Exception {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(fromAddress);
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(htmlBody, true);
        mailSender.send(message);
    }

    static String buildOtpEmailHtml(String otpCode, Instant expiresAt) {
        String expiry = VN_TIME.format(expiresAt);
        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head><meta charset="UTF-8"><title>Mã xác nhận đăng ký</title></head>
                <body style="font-family:sans-serif;max-width:480px;margin:auto;padding:24px">
                  <h2 style="color:#1a3a5c">Mã xác nhận đăng ký tài khoản</h2>
                  <p>Chào bạn,</p>
                  <p>Mã OTP xác nhận đăng ký của bạn là:</p>
                  <div style="font-size:36px;font-weight:bold;letter-spacing:8px;
                              background:#f0f4f8;padding:16px 24px;border-radius:8px;
                              text-align:center;color:#1a3a5c">%s</div>
                  <p style="margin-top:16px">Mã có hiệu lực đến <strong>%s</strong> (giờ Việt Nam).</p>
                  <p style="color:#666;font-size:13px">
                    Nếu bạn không yêu cầu đăng ký tài khoản, hãy bỏ qua email này.
                    Mã chỉ có hiệu lực một lần và sẽ hết hạn tự động.
                  </p>
                  <hr style="border:none;border-top:1px solid #eee;margin:24px 0">
                  <p style="color:#999;font-size:11px">Core Banking — Dịch vụ ngân hàng số</p>
                </body>
                </html>
                """.formatted(otpCode, expiry);
    }
}
