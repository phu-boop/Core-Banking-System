CREATE TABLE notification_schema.notification_delivery_outbox (
    notification_id UUID PRIMARY KEY
        REFERENCES notification_schema.notifications(notification_id),
    status VARCHAR(32) NOT NULL
        CHECK (status IN ('PENDING', 'IN_PROGRESS', 'RECONCILIATION_REQUIRED', 'COMPLETED')),
    claim_token UUID,
    lease_expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((status = 'IN_PROGRESS') = (lease_expires_at IS NOT NULL)),
    CHECK ((status IN ('IN_PROGRESS', 'RECONCILIATION_REQUIRED')) = (claim_token IS NOT NULL))
);

ALTER TABLE notification_schema.notification_attempts
    ADD COLUMN dispatch_claim_token UUID;

CREATE UNIQUE INDEX idx_notification_attempts_dispatch_claim
    ON notification_schema.notification_attempts(notification_id, dispatch_claim_token)
    WHERE dispatch_claim_token IS NOT NULL;

CREATE INDEX idx_notification_delivery_outbox_pending
    ON notification_schema.notification_delivery_outbox(created_at)
    WHERE status = 'PENDING';

CREATE INDEX idx_notification_delivery_outbox_expired
    ON notification_schema.notification_delivery_outbox(lease_expires_at)
    WHERE status = 'IN_PROGRESS';
