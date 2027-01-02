CREATE TABLE transfer_schema.transfer_limit_policy (
    operation_type VARCHAR(32) PRIMARY KEY
        CHECK (operation_type IN ('INTERNAL', 'INTERBANK', 'CORPORATE_OUTBOUND')),
    currency VARCHAR(3) NOT NULL DEFAULT 'VND' CHECK (currency = 'VND'),
    max_per_txn_amount NUMERIC(19,2) NOT NULL CHECK (max_per_txn_amount > 0),
    max_daily_amount NUMERIC(19,2) NOT NULL CHECK (max_daily_amount >= max_per_txn_amount),
    fee_mode VARCHAR(16) NOT NULL CHECK (fee_mode IN ('FIXED', 'PERCENT')),
    fee_value NUMERIC(19,4) NOT NULL CHECK (fee_value >= 0),
    min_fee_amount NUMERIC(19,2) NOT NULL DEFAULT 0.00 CHECK (min_fee_amount >= 0),
    max_fee_amount NUMERIC(19,2) CHECK (max_fee_amount IS NULL OR max_fee_amount >= min_fee_amount),
    updated_by VARCHAR(255) NOT NULL DEFAULT 'system/mvp-seed',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO transfer_schema.transfer_limit_policy (
    operation_type, currency, max_per_txn_amount, max_daily_amount,
    fee_mode, fee_value, min_fee_amount, max_fee_amount, updated_by
) VALUES
    ('INTERNAL', 'VND', 100000000.00, 500000000.00, 'FIXED', 0.0000, 0.00, 0.00, 'system/mvp-seed'),
    ('INTERBANK', 'VND', 500000000.00, 2000000000.00, 'FIXED', 11000.0000, 11000.00, 11000.00, 'system/mvp-seed'),
    ('CORPORATE_OUTBOUND', 'VND', 2000000000.00, 10000000000.00, 'PERCENT', 0.0500, 10000.00, 500000.00, 'system/mvp-seed');

GRANT SELECT, INSERT, UPDATE ON transfer_schema.transfer_limit_policy TO transfer_service_app;
