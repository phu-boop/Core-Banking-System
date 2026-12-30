package com.banking.platform.identityprovisioner.application;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM encryption of registration OTP codes for transit through Kafka and
 * the registration OTP outbox (spec section 9.1). The plaintext OTP never leaves
 * the provisioner process in clear text; notification-service decrypts it with the
 * same key immediately before rendering the email.
 *
 * <p>Key source: {@code provisioner.self-registration.otp-encryption-key} backed by
 * {@code REGISTRATION_OTP_ENCRYPTION_KEY} (base64, 32 bytes). A documented dev-only
 * default keeps the local/demo flow working; production must rotate it.
 */
@Component
public class RegistrationOtpCipher {

    /** Dev-only default key; keep in sync with application.yml. Never use in production. */
    public static final String DEV_KEY_BASE64 = "ZGV2LW9ubHktb3RwLWxpZmVjeWNsZS1rZXktMzJieXQ=";

    private static final Logger log = LoggerFactory.getLogger(RegistrationOtpCipher.class);
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private final SecretKeySpec key;

    public RegistrationOtpCipher(
            @org.springframework.beans.factory.annotation.Value(
                    "${provisioner.registration-otp.encryption-key:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=}")
            String base64Key) {
        String keySource = (base64Key == null || base64Key.isBlank()) ? DEV_KEY_BASE64 : base64Key;
        if (DEV_KEY_BASE64.equals(keySource)) {
            log.warn("Using the DEV-ONLY default REGISTRATION_OTP_ENCRYPTION_KEY. "
                    + "Set a rotated 32-byte base64 key before any production deployment.");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(keySource);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "REGISTRATION_OTP_ENCRYPTION_KEY must be valid base64", e);
        }
        if (decoded.length != 32) {
            throw new IllegalStateException(
                    "REGISTRATION_OTP_ENCRYPTION_KEY must decode to exactly 32 bytes");
        }
        this.key = new SecretKeySpec(decoded, "AES");
    }

    /** Encrypts the OTP into {@code base64(iv || ciphertext+tag)}. */
    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(encrypted, 0, out, iv.length, encrypted.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot encrypt registration OTP", e);
        }
    }

    /** Decrypts a value produced by {@link #encrypt(String)}. */
    public String decrypt(String encoded) {
        try {
            byte[] all = Base64.getDecoder().decode(encoded);
            byte[] iv = Arrays.copyOfRange(all, 0, IV_LENGTH_BYTES);
            byte[] encrypted = Arrays.copyOfRange(all, IV_LENGTH_BYTES, all.length);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot decrypt registration OTP cipher", e);
        }
    }
}
