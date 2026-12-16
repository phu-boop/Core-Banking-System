ALTER TABLE notification_schema.notifications
    ADD COLUMN resource_type VARCHAR(32),
    ADD COLUMN resource_id UUID,
    ADD COLUMN failure_code VARCHAR(64),
    ADD COLUMN read_at TIMESTAMPTZ;

CREATE INDEX idx_notifications_inbox
    ON notification_schema.notifications(recipient_ref, created_at DESC)
    WHERE channel = 'IN_APP';

GRANT SELECT, INSERT ON notification_schema.notifications TO notification_service_app;
GRANT UPDATE (
    status,
    updated_at,
    resource_type,
    resource_id,
    failure_code,
    read_at
) ON notification_schema.notifications TO notification_service_app;
GRANT SELECT, INSERT ON notification_schema.notification_attempts TO notification_service_app;
GRANT UPDATE (
    status,
    provider_reference,
    error_code,
    attempted_at,
    dispatch_claim_token
) ON notification_schema.notification_attempts TO notification_service_app;
GRANT SELECT, INSERT ON notification_schema.notification_delivery_outbox
    TO notification_service_app;
GRANT UPDATE (status, claim_token, lease_expires_at, updated_at)
    ON notification_schema.notification_delivery_outbox TO notification_service_app;
GRANT INSERT ON notification_schema.processed_events TO notification_service_app;
