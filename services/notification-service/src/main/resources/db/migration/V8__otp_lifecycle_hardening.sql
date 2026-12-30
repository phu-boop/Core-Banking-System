-- ============================================================
-- V8: OTP lifecycle hardening in notification-service
-- ============================================================

-- 1. Add unique constraint on (request_id) so a resend event UPSERTS the token
ALTER TABLE notification_schema.otp_tokens
    ADD CONSTRAINT otp_tokens_request_id_unique UNIQUE (request_id);

-- 2. Add otp_cipher_temp column (AES-256-GCM Base64Url) replacing plaintext
ALTER TABLE notification_schema.otp_tokens
    ADD COLUMN IF NOT EXISTS otp_cipher_temp VARCHAR(256);

-- 3. Drop the plaintext column (must clear any existing data first)
UPDATE notification_schema.otp_tokens SET plaintext_otp_temp = NULL;
ALTER TABLE notification_schema.otp_tokens DROP COLUMN IF EXISTS plaintext_otp_temp;

-- 4. Add partial index for pending cipher-cleared cleanup
CREATE INDEX IF NOT EXISTS otp_tokens_cipher_cleanup_idx
    ON notification_schema.otp_tokens (expires_at)
    WHERE redeemed_at IS NULL AND otp_cipher_temp IS NOT NULL;

-- 5. Grant UPDATE on new column (already covered by existing table grant)
-- (notification_service_app already has SELECT, INSERT, UPDATE on otp_tokens — no change)
