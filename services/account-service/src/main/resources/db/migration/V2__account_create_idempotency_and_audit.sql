CREATE TABLE account_schema.account_idempotency_record (
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    operation VARCHAR(32) NOT NULL CHECK (operation = 'ACCOUNT_CREATE'),
    idempotency_key TEXT NOT NULL CHECK (length(idempotency_key) BETWEEN 1 AND 128),
    payload_hash CHAR(64) NOT NULL CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    response_body JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (actor, operation, idempotency_key)
);

CREATE TABLE account_schema.account_audit (
    audit_id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES account_schema.account (account_id),
    party_id UUID NOT NULL,
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    action VARCHAR(32) NOT NULL CHECK (action = 'ACCOUNT_CREATE'),
    account_type VARCHAR(16) NOT NULL CHECK (account_type = 'PAYMENT'),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'VND'),
    status VARCHAR(8) NOT NULL CHECK (status = 'ACTIVE'),
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE OR REPLACE FUNCTION account_schema.prevent_account_audit_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Account audit records are append-only';
END;
$$;

CREATE TRIGGER account_audit_append_only
    BEFORE UPDATE OR DELETE ON account_schema.account_audit
    FOR EACH ROW
    EXECUTE FUNCTION account_schema.prevent_account_audit_mutation();

GRANT SELECT, INSERT, UPDATE ON account_schema.account_idempotency_record TO account_service_app;
GRANT SELECT, INSERT ON account_schema.account_audit TO account_service_app;
