ALTER TABLE transfer_schema.retail_transfer
    ADD COLUMN failure_code VARCHAR(64);

ALTER TABLE transfer_schema.retail_transfer_idempotency
    ADD COLUMN actor_user_id UUID;

CREATE TABLE transfer_schema.transfer_event_outbox (
    event_id UUID PRIMARY KEY,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(128) NOT NULL,
    schema_version INTEGER NOT NULL,
    payload JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(16) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    lease_until TIMESTAMPTZ,
    published_at TIMESTAMPTZ,
    last_error VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT transfer_event_outbox_status_check
        CHECK (status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED')),
    CONSTRAINT transfer_event_outbox_aggregate_event_unique
        UNIQUE (aggregate_id, event_type)
);

CREATE INDEX transfer_event_outbox_pending_idx
    ON transfer_schema.transfer_event_outbox(status, next_attempt_at, created_at);

GRANT SELECT, INSERT ON transfer_schema.transfer_event_outbox TO transfer_service_app;
GRANT UPDATE (
    status,
    attempt_count,
    next_attempt_at,
    lease_until,
    published_at,
    last_error,
    updated_at
) ON transfer_schema.transfer_event_outbox TO transfer_service_app;
GRANT UPDATE (status, ledger_journal_id, failure_code, updated_at)
    ON transfer_schema.retail_transfer TO transfer_service_app;
