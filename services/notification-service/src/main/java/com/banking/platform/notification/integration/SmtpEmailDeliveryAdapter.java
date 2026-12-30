package com.banking.platform.notification.integration;

import com.banking.platform.notification.application.OtpCipherHelper;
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
 * SMTP email delivery adapter for REGISTRATION_OTP notifications.
 * Decrypts the AES-256-GCM cipher from the token row, renders the HTML email,
 * and ALWAYS clears the cipher column on every terminal outcome (closed F-04).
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
    private final OtpCipherHelper cipherHelper;
    private final String fromAddress;
    private final String otpSubject;

    public SmtpEmailDeliveryAdapter(
            JavaMailSender mailSender,
            OtpTokenRepository otpTokenRepository,
            @Qualifier("mockNotificationDeliveryAdapter") NotificationDeliveryPort mockFallback,
            OtpCipherHelper cipherHelper,
            @Value("${notification.mail.from:noreply@banking.local}") String fromAddress,
            @Value("${notification.mail.otp-subject:Mã xác nhận đăng ký}") String otpSubject) {
        this.mailSender = mailSender;
        this.otpTokenRepository = otpTokenRepository;
        this.mockFallback = mockFallback;
        this.cipherHelper = cipherHelper;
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
            log.warn("No OTP token found for notificationId={}", notification.notificationId());
            return new DeliveryResult(NotificationStatus.FAILED, null, "OTP_TOKEN_NOT_FOUND");
        }
        OtpTokenRecord token = tokenOpt.get();

        try {
            if (token.expiresAt().isBefore(Instant.now())) {
                log.info("OTP token expired for notificationId={}", notification.notificationId());
                return new DeliveryResult(NotificationStatus.FAILED, null, "OTP_TOKEN_EXPIRED");
            }

            if (token.otpCipherTemp() == null) {
                // Idempotent: already sent and cleared, or never arrived
                if (token.emailSentAt() != null) {
                    return new DeliveryResult(NotificationStatus.DELIVERED,
                            "already-sent-" + token.tokenId(), null);
                }
                log.warn("OTP cipher already cleared for notificationId={}", notification.notificationId());
                return new DeliveryResult(NotificationStatus.FAILED, null, "OTP_CIPHER_CLEARED");
            }

            // Decrypt OTP — plaintext lives only in-memory from here
            String otpCode;
            try {
                otpCode = cipherHelper.decrypt(token.otpCipherTemp());
            } catch (Exception e) {
                log.error("OTP decryption failed for notificationId={}", notification.notificationId());
                return new DeliveryResult(NotificationStatus.FAILED, null, "OTP_DECRYPT_FAILED");
            }

            String htmlBody = buildOtpEmailHtml(otpCode, token.expiresAt(),
                    token.requestId().toString().substring(0, 8));

            try {
                sendMimeMessage(token.recipientEmail(), otpSubject, htmlBody);
            } catch (Exception e) {
                // Recipient email is intentionally NOT logged (PII/F-19)
                log.error("SMTP send failed for notificationId={}", notification.notificationId());
                return new DeliveryResult(NotificationStatus.FAILED, null, "SMTP_SEND_FAILED");
            }

            log.info("OTP email sent for notificationId={} requestId={}",
                    notification.notificationId(), token.requestId());
            return new DeliveryResult(NotificationStatus.DELIVERED,
                    "smtp-" + token.tokenId(), null);

        } finally {
            // ALWAYS clear cipher on exit — delivered OR any failure (closes F-04 storage)
            try {
                otpTokenRepository.clearCipherTemp(token.tokenId());
            } catch (Exception e) {
                log.error("Failed to clear cipher for tokenId={}", token.tokenId());
            }
        }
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

    static String buildOtpEmailHtml(String otpCode, Instant expiresAt, String requestIdPrefix) {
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
                  <p style="color:#888;font-size:12px">Mã yêu cầu: %s…</p>
                  <p style="color:#666;font-size:13px">
                    Nếu bạn không yêu cầu đăng ký, hãy bỏ qua email này.
                    Mã chỉ có hiệu lực một lần và sẽ hết hạn tự động.
                  </p>
                  <hr style="border:none;border-top:1px solid #eee;margin:24px 0">
                  <p style="color:#999;font-size:11px">Core Banking — Dịch vụ ngân hàng số</p>
                </body>
                </html>
                """.formatted(otpCode, expiry, requestIdPrefix);
    }
}
