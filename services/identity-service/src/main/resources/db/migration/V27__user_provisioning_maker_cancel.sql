-- Allow idempotent maker cancellation of pending user-provisioning requests.
ALTER TABLE identity_schema.user_provisioning_idempotency_record
    DROP CONSTRAINT IF EXISTS user_provisioning_idempotency_record_operation_check;

ALTER TABLE identity_schema.user_provisioning_idempotency_record
    ADD CONSTRAINT user_provisioning_idempotency_record_operation_check
    CHECK (operation IN (
        'USER_PROVISIONING_REQUEST',
        'USER_PROVISIONING_DECISION',
        'USER_PROVISIONING_APPLY',
        'USER_PROVISIONING_ACTIVATE',
        'USER_PROVISIONING_CANCEL',
        'SELF_REGISTRATION',
        'SELF_REGISTRATION_VERIFY',
        'SELF_REGISTRATION_RESEND',
        'SELF_REGISTRATION_PASSWORD_SETUP'
    ));
