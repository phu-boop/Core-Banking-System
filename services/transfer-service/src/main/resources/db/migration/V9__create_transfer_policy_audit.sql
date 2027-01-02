CREATE TABLE transfer_schema.transfer_limit_policy_audit (
    audit_id UUID PRIMARY KEY,
    operation_type VARCHAR(32) NOT NULL,
    before_max_per_txn_amount NUMERIC(19,2) NOT NULL,
    before_max_daily_amount NUMERIC(19,2) NOT NULL,
    before_fee_mode VARCHAR(16) NOT NULL,
    before_fee_value NUMERIC(19,4) NOT NULL,
    after_max_per_txn_amount NUMERIC(19,2) NOT NULL,
    after_max_daily_amount NUMERIC(19,2) NOT NULL,
    after_fee_mode VARCHAR(16) NOT NULL,
    after_fee_value NUMERIC(19,4) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX transfer_limit_policy_audit_op_idx
    ON transfer_schema.transfer_limit_policy_audit (operation_type, created_at DESC);

GRANT SELECT, INSERT ON transfer_schema.transfer_limit_policy_audit TO transfer_service_app;
