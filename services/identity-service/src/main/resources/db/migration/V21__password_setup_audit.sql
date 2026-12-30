-- ============================================================
-- V21: Add password setup audit action and idempotency operation
-- for self-registration execute-actions-email flow.
-- ============================================================

-- ----------------------------------------------------------------
-- 1. Add SELF_REGISTRATION_PASSWORD_SETUP_SENT to audit action CHECK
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
        'SELF_REGISTRATION_EXPIRED',
        'SELF_REGISTRATION_PASSWORD_SETUP_SENT'
    ));

-- ----------------------------------------------------------------
-- 2. Add SELF_REGISTRATION_PASSWORD_SETUP to idempotency operation CHECK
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
        'SELF_REGISTRATION_RESEND',
        'SELF_REGISTRATION_PASSWORD_SETUP'
    ));
