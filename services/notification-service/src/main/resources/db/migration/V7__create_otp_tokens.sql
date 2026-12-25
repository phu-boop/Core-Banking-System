-- ============================================================
-- V5: OTP tokens for user self-registration email verification
-- ============================================================

CREATE TABLE notification_schema.otp_tokens (
    token_id            UUID PRIMARY KEY,
    request_id          UUID         NOT NULL,
    recipient_email     VARCHAR(320) NOT NULL CHECK (length(recipient_email) > 0),
    otp_code_hash       VARCHAR(128) NOT NULL CHECK (length(otp_code_hash) > 0),
    salt                VARCHAR(64)  NOT NULL CHECK (length(salt) > 0),
    plaintext_otp_temp  VARCHAR(16),  -- cleared after successful email delivery
    expires_at          TIMESTAMPTZ  NOT NULL,
    redeemed_at         TIMESTAMPTZ,
    email_sent_at       TIMESTAMPTZ,
    notification_id     UUID REFERENCES notification_schema.notifications (notification_id),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX otp_tokens_request_idx
    ON notification_schema.otp_tokens (request_id);

CREATE INDEX otp_tokens_expires_idx
    ON notification_schema.otp_tokens (expires_at)
    WHERE redeemed_at IS NULL;

GRANT SELECT, INSERT, UPDATE ON notification_schema.otp_tokens
    TO notification_service_app;
