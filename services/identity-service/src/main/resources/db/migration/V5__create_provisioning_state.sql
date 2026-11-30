CREATE TABLE identity_schema.provisioning_request (
    request_id UUID PRIMARY KEY,
    idempotency_key TEXT NOT NULL CHECK (length(idempotency_key) > 0),
    actor_subject TEXT NOT NULL CHECK (length(actor_subject) > 0),
    target_user_id UUID,
    action_type VARCHAR(32) NOT NULL CHECK (
        action_type IN (
            'CREATE_MAPPING',
            'SET_PARTY',
            'ASSIGN_ROLE',
            'REVOKE_ASSIGNMENT',
            'DISABLE',
            'ENABLE'
        )
    ),
    payload_json JSONB NOT NULL,
    payload_hash TEXT NOT NULL
        CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    reason TEXT NOT NULL CHECK (length(reason) > 0),
    ticket_reference TEXT NOT NULL CHECK (length(ticket_reference) > 0),
    status VARCHAR(20) NOT NULL CHECK (
        status IN (
            'PENDING_APPROVAL',
            'APPROVED',
            'APPLYING',
            'COMPLETED',
            'FAILED',
            'REJECTED',
            'CANCELLED',
            'PARTIAL'
        )
    ),
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0)
);

CREATE UNIQUE INDEX provisioning_request_idempotency_idx
    ON identity_schema.provisioning_request
        (actor_subject, idempotency_key);

CREATE TABLE identity_schema.provisioning_approval (
    approval_id UUID PRIMARY KEY,
    request_id UUID NOT NULL
        REFERENCES identity_schema.provisioning_request (request_id)
        ON DELETE RESTRICT,
    approver_subject TEXT NOT NULL CHECK (length(approver_subject) > 0),
    approver_user_id UUID,
    payload_hash TEXT NOT NULL
        CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    approved_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT provisioning_approval_distinct_actor
        CHECK (approver_subject <> ''),
    CONSTRAINT provisioning_approval_single_approval
        UNIQUE (request_id)
);

CREATE TABLE identity_schema.provisioning_operation (
    operation_id UUID PRIMARY KEY,
    request_id UUID NOT NULL
        REFERENCES identity_schema.provisioning_request (request_id)
        ON DELETE RESTRICT,
    status VARCHAR(20) NOT NULL CHECK (
        status IN (
            'PENDING',
            'APPLYING',
            'COMPLETED',
            'FAILED',
            'PARTIAL'
        )
    ),
    retry_count INTEGER NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    CONSTRAINT provisioning_operation_request_unique UNIQUE (request_id)
);

CREATE TABLE identity_schema.provisioning_step (
    step_id UUID PRIMARY KEY,
    operation_id UUID NOT NULL
        REFERENCES identity_schema.provisioning_operation (operation_id)
        ON DELETE RESTRICT,
    external_system VARCHAR(32) NOT NULL CHECK (
        external_system IN ('IDENTITY', 'KEYCLOAK', 'PARTY')
    ),
    step_name VARCHAR(32) NOT NULL CHECK (length(step_name) > 0),
    status VARCHAR(20) NOT NULL CHECK (
        status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'RETRY_PENDING')
    ),
    retry_count INTEGER NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
    last_error_code TEXT,
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    CONSTRAINT provisioning_step_unique UNIQUE (operation_id, external_system, step_name)
);

CREATE TABLE identity_schema.provisioning_audit (
    audit_id UUID PRIMARY KEY,
    actor_subject TEXT NOT NULL,
    approver_subject TEXT,
    target_user_id UUID,
    action TEXT NOT NULL CHECK (length(action) > 0),
    before_state JSONB,
    after_state JSONB,
    reason TEXT NOT NULL,
    ticket_reference TEXT NOT NULL,
    result VARCHAR(16) NOT NULL CHECK (
        result IN ('SUCCESS', 'FAILED', 'DENIED', 'PARTIAL')
    ),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0)
);

CREATE INDEX provisioning_request_status_submitted_idx
    ON identity_schema.provisioning_request (status, submitted_at);

CREATE INDEX provisioning_operation_status_idx
    ON identity_schema.provisioning_operation (status, operation_id);

CREATE INDEX provisioning_step_operation_status_idx
    ON identity_schema.provisioning_step (operation_id, status);

CREATE INDEX provisioning_audit_target_occurred_idx
    ON identity_schema.provisioning_audit (target_user_id, occurred_at);

CREATE OR REPLACE FUNCTION identity_schema.prevent_provisioning_audit_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Provisioning audit records are append-only';
END;
$$;

CREATE TRIGGER provisioning_audit_append_only
    BEFORE UPDATE OR DELETE ON identity_schema.provisioning_audit
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.prevent_provisioning_audit_mutation();

CREATE OR REPLACE FUNCTION identity_schema.prevent_provisioning_request_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.request_id IS DISTINCT FROM OLD.request_id
            OR NEW.idempotency_key IS DISTINCT FROM OLD.idempotency_key
            OR NEW.actor_subject IS DISTINCT FROM OLD.actor_subject
            OR NEW.target_user_id IS DISTINCT FROM OLD.target_user_id
            OR NEW.action_type IS DISTINCT FROM OLD.action_type
            OR NEW.payload_json IS DISTINCT FROM OLD.payload_json
            OR NEW.payload_hash IS DISTINCT FROM OLD.payload_hash
            OR NEW.reason IS DISTINCT FROM OLD.reason
            OR NEW.ticket_reference IS DISTINCT FROM OLD.ticket_reference
            OR NEW.submitted_at IS DISTINCT FROM OLD.submitted_at
            OR NEW.correlation_id IS DISTINCT FROM OLD.correlation_id THEN
        RAISE EXCEPTION 'Provisioning requests are immutable';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER provisioning_request_immutable
    BEFORE UPDATE ON identity_schema.provisioning_request
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.prevent_provisioning_request_mutation();

CREATE OR REPLACE FUNCTION identity_schema.validate_provisioning_approval()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    request_actor TEXT;
    request_hash TEXT;
    request_status TEXT;
BEGIN
    SELECT actor_subject, payload_hash, status
    INTO request_actor, request_hash, request_status
    FROM identity_schema.provisioning_request
    WHERE request_id = NEW.request_id;

    IF request_status IS DISTINCT FROM 'PENDING_APPROVAL' THEN
        RAISE EXCEPTION 'Provisioning request is not pending approval';
    END IF;
    IF NEW.approver_subject = request_actor THEN
        RAISE EXCEPTION 'Provisioning approver must differ from requester';
    END IF;
    IF NEW.payload_hash IS DISTINCT FROM request_hash THEN
        RAISE EXCEPTION 'Provisioning approval payload hash does not match request';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER provisioning_approval_valid
    BEFORE INSERT ON identity_schema.provisioning_approval
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.validate_provisioning_approval();

GRANT SELECT, INSERT, UPDATE ON
    identity_schema.provisioning_request,
    identity_schema.provisioning_approval,
    identity_schema.provisioning_operation,
    identity_schema.provisioning_step
TO identity_service_provisioner;

GRANT SELECT, INSERT ON identity_schema.provisioning_audit
    TO identity_service_provisioner;
