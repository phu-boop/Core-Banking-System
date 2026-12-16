GRANT SELECT, INSERT ON transfer_schema.transfers TO transfer_service_app;
GRANT UPDATE (
    approval_request_id,
    approval_policy_version,
    approval_status,
    payment_request_id,
    payment_status,
    status,
    updated_at
) ON transfer_schema.transfers TO transfer_service_app;

GRANT SELECT, INSERT
    ON transfer_schema.transfer_idempotency TO transfer_service_app;
GRANT INSERT
    ON transfer_schema.transfer_audit TO transfer_service_app;

GRANT SELECT, INSERT
    ON transfer_schema.retail_transfer TO transfer_service_app;
GRANT UPDATE (status, ledger_journal_id, updated_at)
    ON transfer_schema.retail_transfer TO transfer_service_app;
GRANT SELECT, INSERT
    ON transfer_schema.retail_transfer_idempotency TO transfer_service_app;
