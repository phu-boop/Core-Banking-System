package com.banking.platform.identityprovisioner.application;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Thin AES-256-GCM encrypt/decrypt wrapper for OTP codes.
 *
 * <p>Wire format: Base64Url(12-byte IV | ciphertext-with-16-byte-GCM-tag)
 *
 * <p>PRODUCTION: inject a 32-byte key from a secret store (KMS/Vault) via
 * {@code REGISTRATION_OTP_ENCRYPTION_KEY} environment variable (Base64-encoded).
 * Rotate keys by introducing a new keyId and running the notification-service
 * on the new key; existing in-flight tokens expire within 15 minutes.
 */
public final class OtpCipher {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;

    public OtpCipher(byte[] keyBytes) {
        if (keyBytes.length != 32) {
            throw new IllegalArgumentException(
                    "OTP encryption key must be exactly 32 bytes (AES-256)");
        }
        this.key = new SecretKeySpec(keyBytes, "AES");
    }

    public static OtpCipher fromBase64(String base64Key) {
        return new OtpCipher(Base64.getDecoder().decode(base64Key));
    }

    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherBytes = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = ByteBuffer.allocate(IV_LENGTH + cipherBytes.length)
                    .put(iv).put(cipherBytes).array();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(combined);
        } catch (Exception e) {
            throw new IllegalStateException("OTP encryption failed", e);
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
