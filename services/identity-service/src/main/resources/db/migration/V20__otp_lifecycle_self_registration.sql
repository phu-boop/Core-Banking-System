-- ============================================================
-- V20: OTP lifecycle hardening for self-registration
-- Implements spec otp-lifecycle-audit-and-implementation-spec.md sections 6–12.
-- ============================================================

-- ----------------------------------------------------------------
-- 1. New columns on user_provisioning_request
-- ----------------------------------------------------------------

ALTER TABLE identity_schema.user_provisioning_request
    ADD COLUMN IF NOT EXISTS otp_status VARCHAR(16)
        NOT NULL DEFAULT 'PENDING'
        CHECK (otp_status IN ('PENDING','VERIFIED','EXPIRED','LOCKED','SUPERSEDED')),
    ADD COLUMN IF NOT EXISTS otp_resent_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS otp_resent_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS registration_expires_at TIMESTAMPTZ
        NOT NULL DEFAULT (CURRENT_TIMESTAMP + interval '30 minutes'),
    ADD COLUMN IF NOT EXISTS registered_username VARCHAR(255),
    ADD COLUMN IF NOT EXISTS registered_email VARCHAR(320);

-- Back-fill otp_status from existing column state
UPDATE identity_schema.user_provisioning_request
SET otp_status = CASE
    WHEN request_type = 'SELF_REGISTRATION' AND otp_redeemed_at IS NOT NULL THEN 'VERIFIED'
    WHEN request_type = 'SELF_REGISTRATION' AND otp_attempt_count >= 5 THEN 'LOCKED'
    WHEN request_type = 'SELF_REGISTRATION' AND otp_expires_at IS NOT NULL
         AND otp_expires_at < CURRENT_TIMESTAMP THEN 'EXPIRED'
    ELSE 'PENDING'
END
WHERE request_type = 'SELF_REGISTRATION';

-- Back-fill registration_expires_at for existing rows (use created_at + 30m)
UPDATE identity_schema.user_provisioning_request
SET registration_expires_at = created_at + interval '30 minutes'
WHERE request_type = 'SELF_REGISTRATION';

-- Back-fill snapshot columns (store original values now)
UPDATE identity_schema.user_provisioning_request
SET registered_username = username,
    registered_email    = email
WHERE request_type = 'SELF_REGISTRATION';

-- ----------------------------------------------------------------
-- 2. Remove OTP_VERIFIED from status set; add EXPIRED
--    (migrate any existing OTP_VERIFIED rows to PARTIAL first)
-- ----------------------------------------------------------------

UPDATE identity_schema.user_provisioning_request
SET status = 'PARTIAL'
WHERE request_type = 'SELF_REGISTRATION' AND status = 'OTP_VERIFIED';

ALTER TABLE identity_schema.user_provisioning_request
    DROP CONSTRAINT IF EXISTS user_provisioning_request_status_check;

ALTER TABLE identity_schema.user_provisioning_request
    ADD CONSTRAINT user_provisioning_request_status_check
    CHECK (status IN (
        'PENDING_APPROVAL', 'APPROVED', 'PARTIAL',
        'READY_TO_ACTIVATE', 'COMPLETED', 'REJECTED', 'CANCELLED',
        'PENDING_OTP_VERIFICATION', 'EXPIRED'
    ));

-- ----------------------------------------------------------------
-- 3. Rewrite upr_decision_pair to cover EXPIRED + allow SELF_REGISTRATION
--    REJECTED/EXPIRED with NULL decision
-- ----------------------------------------------------------------

ALTER TABLE identity_schema.user_provisioning_request
    DROP CONSTRAINT IF EXISTS upr_decision_pair;

ALTER TABLE identity_schema.user_provisioning_request
    ADD CONSTRAINT upr_decision_pair CHECK (
        (status = 'PENDING_APPROVAL'
            AND decision IS NULL AND decided_by_user_id IS NULL)
     OR (request_type = 'SELF_REGISTRATION'
            AND status IN ('PENDING_OTP_VERIFICATION','PARTIAL','READY_TO_ACTIVATE',
                           'COMPLETED','REJECTED','EXPIRED')
            AND decision IS NULL AND decided_by_user_id IS NULL)
     OR (request_type <> 'SELF_REGISTRATION'
            AND status IN ('APPROVED','PARTIAL','READY_TO_ACTIVATE','COMPLETED')
            AND decision = 'APPROVE' AND decided_by_user_id IS NOT NULL)
     OR (status = 'REJECTED'
            AND request_type <> 'SELF_REGISTRATION'
            AND decision = 'REJECT' AND decided_by_user_id IS NOT NULL)
     OR (status = 'CANCELLED')
    );

-- ----------------------------------------------------------------
-- 4. Tombstone trigger: allow username/email mutation only when
--    transitioning to terminal status (EXPIRED, REJECTED, CANCELLED)
-- ----------------------------------------------------------------

CREATE OR REPLACE FUNCTION identity_schema.tombstone_self_registration()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    -- Only act on SELF_REGISTRATION rows moving to a terminal status
    IF NEW.request_type = 'SELF_REGISTRATION'
       AND NEW.status IN ('EXPIRED', 'REJECTED', 'CANCELLED')
       AND OLD.status NOT IN ('EXPIRED', 'REJECTED', 'CANCELLED') THEN
        -- Snapshot original values before tombstone if not yet done
        IF NEW.registered_username IS NULL THEN
            NEW.registered_username := NEW.username;
        END IF;
        IF NEW.registered_email IS NULL THEN
            NEW.registered_email := NEW.email;
        END IF;
        -- Append a short suffix so the unique index releases the original value
        NEW.username := NEW.username || ':exp:' || substring(NEW.request_id::text, 1, 8);
        NEW.email    := NEW.email    || ':exp:' || substring(NEW.request_id::text, 1, 8);
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER self_registration_tombstone
    BEFORE UPDATE ON identity_schema.user_provisioning_request
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.tombstone_self_registration();

-- ----------------------------------------------------------------
-- 5. Extend idempotency operation CHECK with SELF_REGISTRATION_RESEND
-- ----------------------------------------------------------------

ALTER TABLE identity_schema.user_provisioning_idempotency_record
    DROP CONSTRAINT IF EXISTS user_provisioning_idempotency_record_operation_check;

ALTER TABLE identity_schema.user_provisioning_idempotency_record
    ADD CONSTRAINT user_provisioning_idempotency_record_operation_check
    CHECK (operation IN (
        'USER_PROVISIONING_REQUEST',
        'USER_PROVISIONING_DECISION',
        'USER_PROVISIONING_APPLY',
        'USER_PROVISIONING_ACTIVATE',
        'SELF_REGISTRATION',
        'SELF_REGISTRATION_VERIFY',
        'SELF_REGISTRATION_RESEND'
    ));

-- ----------------------------------------------------------------
-- 6. Extend audit action CHECK with self-registration actions
-- ----------------------------------------------------------------

ALTER TABLE identity_schema.user_provisioning_audit
    DROP CONSTRAINT IF EXISTS user_provisioning_audit_action_check;

ALTER TABLE identity_schema.user_provisioning_audit
    ADD CONSTRAINT user_provisioning_audit_action_check
    CHECK (action IN (
        'REQUEST_CREATED', 'REQUEST_APPROVED', 'REQUEST_REJECTED',
        'REQUEST_APPLIED', 'REQUEST_ACTIVATED', 'REQUEST_CANCELLED', 'REQUEST_FAILED',
        'SELF_REGISTRATION_CREATED', 'OTP_VERIFIED', 'OTP_RESENT',
        'SELF_REGISTRATION_COMPLETED', 'SELF_REGISTRATION_REJECTED',
        'SELF_REGISTRATION_EXPIRED'
    ));

-- ----------------------------------------------------------------
-- 7. Outbox table for provisioner-side OTP event publishing
-- ----------------------------------------------------------------

CREATE TABLE identity_schema.registration_otp_outbox (
    outbox_id   UUID PRIMARY KEY,
    request_id  UUID NOT NULL,
    payload     JSONB NOT NULL,
    published_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX registration_otp_outbox_pending_idx
    ON identity_schema.registration_otp_outbox (created_at)
    WHERE published_at IS NULL;

GRANT SELECT, INSERT, UPDATE ON identity_schema.registration_otp_outbox
    TO identity_service_provisioner;

-- ----------------------------------------------------------------
-- 8. Rate-limit v2 table (fixed-window, keyed by kind+key_value)
-- ----------------------------------------------------------------

CREATE TABLE identity_schema.self_registration_rate_limit_v2 (
    kind          VARCHAR(16)  NOT NULL CHECK (kind IN ('REGISTER_IP','REGISTER_EMAIL','RESEND_IP')),
    key_value     VARCHAR(320) NOT NULL,
    window_start  TIMESTAMPTZ  NOT NULL,
    attempt_count INTEGER      NOT NULL DEFAULT 1,
    PRIMARY KEY (kind, key_value, window_start)
);

CREATE INDEX self_registration_rate_limit_v2_lookup_idx
    ON identity_schema.self_registration_rate_limit_v2 (kind, key_value, window_start);

GRANT SELECT, INSERT, UPDATE ON identity_schema.self_registration_rate_limit_v2
    TO identity_service_provisioner;
