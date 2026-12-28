-- ============================================================
-- V17: Self-registration support
-- Adds SELF_REGISTRATION request type, OTP lifecycle columns,
-- new statuses, and IP-based rate-limiting table.
-- ============================================================

-- 1. Extend request_type CHECK to include SELF_REGISTRATION
ALTER TABLE identity_schema.user_provisioning_request
    DROP CONSTRAINT IF EXISTS user_provisioning_request_request_type_check;

ALTER TABLE identity_schema.user_provisioning_request
    ADD CONSTRAINT user_provisioning_request_request_type_check
    CHECK (request_type IN ('NEW_CUSTOMER', 'LINK_EXISTING_PARTY', 'SELF_REGISTRATION'));

-- 2. Extend status CHECK to include new self-registration statuses
ALTER TABLE identity_schema.user_provisioning_request
    DROP CONSTRAINT IF EXISTS user_provisioning_request_status_check;

ALTER TABLE identity_schema.user_provisioning_request
    ADD CONSTRAINT user_provisioning_request_status_check
    CHECK (status IN (
        'PENDING_APPROVAL', 'APPROVED', 'PARTIAL',
        'READY_TO_ACTIVATE', 'COMPLETED', 'REJECTED', 'CANCELLED',
        'PENDING_OTP_VERIFICATION', 'OTP_VERIFIED'
    ));

-- 3. Extend decision-pair constraint to allow SELF_REGISTRATION statuses
-- (self-registration has no human approver: initiator_user_id = SYSTEM_USER constant)
ALTER TABLE identity_schema.user_provisioning_request
    DROP CONSTRAINT IF EXISTS upr_decision_pair;

ALTER TABLE identity_schema.user_provisioning_request
    ADD CONSTRAINT upr_decision_pair CHECK (
        (status = 'PENDING_APPROVAL'          AND decision IS NULL     AND decided_by_user_id IS NULL)
     OR (status IN ('APPROVED', 'PARTIAL', 'READY_TO_ACTIVATE', 'COMPLETED', 'OTP_VERIFIED')
                                               AND decision = 'APPROVE' AND decided_by_user_id IS NOT NULL)
     OR (status = 'PENDING_OTP_VERIFICATION'  AND decision IS NULL     AND decided_by_user_id IS NULL)
     OR (status = 'REJECTED'                  AND decision = 'REJECT'  AND decided_by_user_id IS NOT NULL)
     OR (status = 'CANCELLED')
    );

-- 4. OTP lifecycle columns
ALTER TABLE identity_schema.user_provisioning_request
    ADD COLUMN IF NOT EXISTS otp_code_hash      VARCHAR(128),
    ADD COLUMN IF NOT EXISTS otp_salt           VARCHAR(64),
    ADD COLUMN IF NOT EXISTS otp_expires_at     TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS otp_redeemed_at    TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS otp_attempt_count  INTEGER NOT NULL DEFAULT 0;

-- 5. Rate-limiting table: 5 attempts per 15-minute window per IP
CREATE TABLE identity_schema.self_registration_rate_limit (
    ip_address   VARCHAR(45)  NOT NULL,
    window_start TIMESTAMPTZ  NOT NULL,
    attempt_count INTEGER      NOT NULL DEFAULT 1,
    PRIMARY KEY (ip_address, window_start)
);

CREATE INDEX self_registration_rate_limit_window_idx
    ON identity_schema.self_registration_rate_limit (ip_address, window_start);

GRANT SELECT, INSERT, UPDATE ON identity_schema.self_registration_rate_limit
    TO identity_service_provisioner;
