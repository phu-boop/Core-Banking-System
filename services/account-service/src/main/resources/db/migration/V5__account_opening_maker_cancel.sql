ALTER TABLE account_schema.account_opening_idempotency_record
    DROP CONSTRAINT account_opening_idempotency_record_operation_check;

ALTER TABLE account_schema.account_opening_idempotency_record
    ADD CONSTRAINT account_opening_idempotency_record_operation_check
    CHECK (operation IN (
        'ACCOUNT_OPENING_REQUEST',
        'ACCOUNT_OPENING_DECISION',
        'ACCOUNT_OPENING_CANCEL'
    ));
