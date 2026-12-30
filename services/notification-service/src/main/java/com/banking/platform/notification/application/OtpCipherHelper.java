package com.banking.platform.notification.application;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM OTP decryption helper for notification-service.
 * Must use the same key as identity-provisioner's OtpCipher.
 * Key is provided via {@code REGISTRATION_OTP_ENCRYPTION_KEY} (Base64, 32 bytes).
 */
@Component
public class OtpCipherHelper {

    private static final Logger log = LoggerFactory.getLogger(OtpCipherHelper.class);
    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;

    public OtpCipherHelper(
            @Value("${notification.otp.encryption-key:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=}")
            String base64Key) {
        byte[] keyBytes = Base64.getDecoder().decode(base64Key);
        if (keyBytes.length != 32) {
            throw new IllegalStateException(
                    "notification.otp.encryption-key must decode to exactly 32 bytes");
        }
        this.key = new SecretKeySpec(keyBytes, "AES");
        if ("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=".equals(base64Key)) {
            log.warn("[PRODUCTION] notification.otp.encryption-key is the insecure dev default. "
                    + "Set REGISTRATION_OTP_ENCRYPTION_KEY before production.");
        }
    }

    public String decrypt(String base64Cipher) {
        try {
            byte[] combined = Base64.getUrlDecoder().decode(base64Cipher);
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH);
            byte[] cipherBytes = new byte[combined.length - IV_LENGTH];
            System.arraycopy(combined, IV_LENGTH, cipherBytes, 0, cipherBytes.length);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("OTP decryption failed", e);
        }
    }
}
