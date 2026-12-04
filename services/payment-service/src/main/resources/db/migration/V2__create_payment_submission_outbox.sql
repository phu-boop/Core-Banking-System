CREATE TABLE payment_schema.payment_submission_outbox (
    payment_id UUID PRIMARY KEY REFERENCES payment_schema.payments(payment_id),
    actor_subject VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL
        CHECK (status IN ('PENDING', 'IN_PROGRESS', 'RECONCILIATION_REQUIRED', 'COMPLETED')),
    claim_token UUID,
    lease_expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((status = 'IN_PROGRESS') = (lease_expires_at IS NOT NULL)),
    CHECK ((status IN ('IN_PROGRESS', 'RECONCILIATION_REQUIRED')) = (claim_token IS NOT NULL))
);

CREATE INDEX idx_payment_submission_outbox_pending
    ON payment_schema.payment_submission_outbox(created_at)
    WHERE status = 'PENDING';

CREATE INDEX idx_payment_submission_outbox_expired
    ON payment_schema.payment_submission_outbox(lease_expires_at)
    WHERE status = 'IN_PROGRESS';
