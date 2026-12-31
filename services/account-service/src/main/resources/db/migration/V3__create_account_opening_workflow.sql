-- ============================================================
-- V3: Teller-assisted Account Opening Workflow (Maker-Checker)
-- Implements docs/specs/account-opening/feature-spec.md (§7).
-- No cross-schema foreign keys; party_id and branch_id are logical refs.
-- ============================================================

CREATE TABLE account_schema.account_opening_request (
    request_id UUID PRIMARY KEY,
    party_id UUID NOT NULL,
    branch_id UUID NOT NULL,
    account_number VARCHAR(34) NOT NULL,
    account_type VARCHAR(16) NOT NULL CHECK (account_type = 'PAYMENT'),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'VND'),
    status VARCHAR(20) NOT NULL CHECK (status IN (
        'PENDING_APPROVAL', 'REJECTED', 'COMPLETED', 'CANCELLED'
    )),
    kyc_reference VARCHAR(128) NOT NULL CHECK (length(kyc_reference) > 0),
    customer_request_reference VARCHAR(128) NOT NULL CHECK (length(customer_request_reference) > 0),
    note VARCHAR(500),
    initiator_user_id UUID NOT NULL,
    initiator_actor TEXT NOT NULL CHECK (length(initiator_actor) > 0),
    decided_by_user_id UUID,
    decided_by_actor TEXT,
    decision VARCHAR(16) CHECK (decision IS NULL OR decision IN ('APPROVE', 'REJECT')),
    decision_reason VARCHAR(500),
    decided_at TIMESTAMPTZ,
    account_id UUID,
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT account_opening_decision_pair CHECK (
        (status = 'PENDING_APPROVAL' AND decision IS NULL AND decided_by_user_id IS NULL)
        OR (status = 'REJECTED' AND decision = 'REJECT' AND decided_by_user_id IS NOT NULL)
        OR (status = 'COMPLETED' AND decision = 'APPROVE' AND decided_by_user_id IS NOT NULL AND account_id IS NOT NULL)
        OR (status = 'CANCELLED')
    )
);

CREATE INDEX account_opening_request_branch_status_idx
    ON account_schema.account_opening_request (branch_id, status, created_at);
CREATE INDEX account_opening_request_party_idx
    ON account_schema.account_opening_request (party_id, created_at);
CREATE INDEX account_opening_request_account_number_idx
    ON account_schema.account_opening_request (account_number);
CREATE UNIQUE INDEX account_opening_request_pending_number_unique
    ON account_schema.account_opening_request (account_number)
    WHERE status = 'PENDING_APPROVAL';

CREATE TABLE account_schema.account_opening_idempotency_record (
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    operation VARCHAR(32) NOT NULL CHECK (operation IN (
        'ACCOUNT_OPENING_REQUEST', 'ACCOUNT_OPENING_DECISION'
    )),
    idempotency_key TEXT NOT NULL CHECK (length(idempotency_key) BETWEEN 1 AND 128),
    payload_hash CHAR(64) NOT NULL CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    response_body JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (actor, operation, idempotency_key)
);

CREATE TABLE account_schema.account_opening_audit (
    audit_id UUID PRIMARY KEY,
    request_id UUID NOT NULL REFERENCES account_schema.account_opening_request (request_id),
    party_id UUID NOT NULL,
    branch_id UUID NOT NULL,
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    actor_user_id UUID,
    action VARCHAR(32) NOT NULL CHECK (action IN (
        'REQUEST_CREATED', 'REQUEST_APPROVED', 'REQUEST_REJECTED',
        'REQUEST_CANCELLED', 'ACCOUNT_CREATED'
    )),
    result VARCHAR(16) NOT NULL CHECK (result IN ('SUCCESS', 'DENIED', 'FAILED')),
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX account_opening_audit_request_idx
    ON account_schema.account_opening_audit (request_id, occurred_at);

CREATE OR REPLACE FUNCTION account_schema.prevent_account_opening_audit_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Account opening audit records are append-only';
END;
$$;

CREATE TRIGGER account_opening_audit_append_only
    BEFORE UPDATE OR DELETE ON account_schema.account_opening_audit
    FOR EACH ROW
    EXECUTE FUNCTION account_schema.prevent_account_opening_audit_mutation();

GRANT SELECT, INSERT, UPDATE ON account_schema.account_opening_request TO account_service_app;
GRANT SELECT, INSERT, UPDATE ON account_schema.account_opening_idempotency_record TO account_service_app;
GRANT SELECT, INSERT ON account_schema.account_opening_audit TO account_service_app;
