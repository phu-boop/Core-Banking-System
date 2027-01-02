ALTER TABLE identity_schema.user_identity
    DROP CONSTRAINT user_identity_status_check;

ALTER TABLE identity_schema.user_identity
    ADD CONSTRAINT user_identity_status_check
    CHECK (status IN ('ACTIVE', 'DISABLED', 'LOCKED'));
