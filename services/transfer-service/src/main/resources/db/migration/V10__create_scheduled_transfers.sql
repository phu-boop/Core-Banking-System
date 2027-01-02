CREATE TABLE transfer_schema.scheduled_transfer (
    schedule_id UUID PRIMARY KEY,
    owner_subject VARCHAR(255) NOT NULL,
    source_account_id UUID NOT NULL,
    destination_account_id UUID NOT NULL,
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'VND' CHECK (currency = 'VND'),
    frequency VARCHAR(16) NOT NULL CHECK (frequency IN ('ONCE', 'DAILY', 'WEEKLY', 'MONTHLY')),
    next_run_date DATE NOT NULL,
    note VARCHAR(200),
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'PAUSED', 'CANCELLED', 'COMPLETED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX scheduled_transfer_owner_idx
    ON transfer_schema.scheduled_transfer (owner_subject, next_run_date ASC);

GRANT SELECT, INSERT, UPDATE, DELETE ON transfer_schema.scheduled_transfer TO transfer_service_app;
