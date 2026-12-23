-- ============================================================
-- V14: User Provisioning Workflow
-- Staff-assisted onboarding: request → approve → apply → activate
-- ============================================================

CREATE TABLE identity_schema.user_provisioning_request (
    request_id UUID PRIMARY KEY,
    request_type VARCHAR(32) NOT NULL CHECK (
        request_type IN ('NEW_CUSTOMER', 'LINK_EXISTING_PARTY')
    ),
    status VARCHAR(32) NOT NULL CHECK (
        status IN ('PENDING_APPROVAL', 'APPROVED', 'PARTIAL',
                   'READY_TO_ACTIVATE', 'COMPLETED', 'REJECTED', 'CANCELLED')
    ),
    branch_id UUID NOT NULL,
    party_id UUID,
    target_user_id UUID NOT NULL,
    keycloak_user_id UUID UNIQUE,
    username VARCHAR(255) NOT NULL CHECK (length(username) > 0),
    email VARCHAR(320) NOT NULL CHECK (length(email) > 0),
    first_name VARCHAR(255),
    last_name VARCHAR(255),
    kyc_reference VARCHAR(128) NOT NULL CHECK (length(kyc_reference) > 0),
    customer_request_reference VARCHAR(128) NOT NULL
        CHECK (length(customer_request_reference) > 0),
    initial_role_version_id UUID,
    note VARCHAR(500),
    party_data JSONB,
    initiator_user_id UUID NOT NULL,
    initiator_actor TEXT NOT NULL CHECK (length(initiator_actor) > 0),
    decided_by_user_id UUID,
    decided_by_actor TEXT,
    decision VARCHAR(16) CHECK (decision IS NULL OR decision IN ('APPROVE', 'REJECT')),
    decision_reason VARCHAR(500),
    decided_at TIMESTAMPTZ,
    applied_by_user_id UUID,
    applied_by_actor TEXT,
    applied_at TIMESTAMPTZ,
    activated_by_user_id UUID,
    activated_by_actor TEXT,
    activated_at TIMESTAMPTZ,
    activation_reference VARCHAR(128),
    payload_hash CHAR(64) NOT NULL CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT upr_target_user_unique UNIQUE (target_user_id),
    CONSTRAINT upr_decision_pair CHECK (
        (status = 'PENDING_APPROVAL' AND decision IS NULL AND decided_by_user_id IS NULL)
        OR (status IN ('APPROVED', 'PARTIAL', 'READY_TO_ACTIVATE', 'COMPLETED')
            AND decision = 'APPROVE' AND decided_by_user_id IS NOT NULL)
        OR (status = 'REJECTED'
            AND decision = 'REJECT' AND decided_by_user_id IS NOT NULL)
        OR (status = 'CANCELLED')
    ),
    CONSTRAINT upr_new_customer_party CHECK (
        request_type = 'NEW_CUSTOMER' OR party_id IS NOT NULL
    ),
    CONSTRAINT upr_maker_checker CHECK (
        decided_by_user_id IS NULL
        OR decided_by_user_id <> initiator_user_id
    )
);

CREATE INDEX upr_branch_status_idx
    ON identity_schema.user_provisioning_request (branch_id, status, created_at);
CREATE INDEX upr_party_idx
    ON identity_schema.user_provisioning_request (party_id, created_at)
    WHERE party_id IS NOT NULL;
CREATE UNIQUE INDEX upr_username_lower_idx
    ON identity_schema.user_provisioning_request (lower(username));
CREATE UNIQUE INDEX upr_email_lower_idx
    ON identity_schema.user_provisioning_request (lower(email));
CREATE UNIQUE INDEX upr_customer_ref_idx
    ON identity_schema.user_provisioning_request (customer_request_reference);

-- Idempotency store for user provisioning operations
CREATE TABLE identity_schema.user_provisioning_idempotency_record (
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    operation VARCHAR(48) NOT NULL CHECK (operation IN (
        'USER_PROVISIONING_REQUEST',
        'USER_PROVISIONING_DECISION',
        'USER_PROVISIONING_APPLY',
        'USER_PROVISIONING_ACTIVATE'
    )),
    idempotency_key TEXT NOT NULL CHECK (length(idempotency_key) BETWEEN 1 AND 128),
    payload_hash CHAR(64) NOT NULL CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    response_body JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (actor, operation, idempotency_key)
);

-- Step tracking for saga/retry
CREATE TABLE identity_schema.user_provisioning_step (
    step_id UUID PRIMARY KEY,
    request_id UUID NOT NULL
        REFERENCES identity_schema.user_provisioning_request (request_id)
        ON DELETE RESTRICT,
    step_name VARCHAR(48) NOT NULL CHECK (step_name IN (
        'PARTY_CREATED',
        'KEYCLOAK_USER_CREATED',
        'IDENTITY_MAPPING_CREATED',
        'ROLE_ASSIGNED',
        'USER_ACTIVATED'
    )),
    step_status VARCHAR(16) NOT NULL CHECK (step_status IN (
        'PENDING', 'SUCCESS', 'FAILED', 'SKIPPED'
    )),
    external_id TEXT,
    error_code VARCHAR(80),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (request_id, step_name)
);

-- Append-only audit log
CREATE TABLE identity_schema.user_provisioning_audit (
    audit_id UUID PRIMARY KEY,
    request_id UUID NOT NULL
        REFERENCES identity_schema.user_provisioning_request (request_id)
        ON DELETE RESTRICT,
    party_id UUID,
    branch_id UUID NOT NULL,
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    actor_user_id UUID,
    action VARCHAR(48) NOT NULL CHECK (action IN (
        'REQUEST_CREATED',
        'REQUEST_APPROVED',
        'REQUEST_REJECTED',
        'REQUEST_APPLIED',
        'REQUEST_ACTIVATED',
        'REQUEST_CANCELLED',
        'REQUEST_FAILED'
    )),
    result VARCHAR(16) NOT NULL CHECK (result IN ('SUCCESS', 'DENIED', 'FAILED')),
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX upr_audit_request_idx
    ON identity_schema.user_provisioning_audit (request_id, occurred_at);
CREATE INDEX upr_audit_branch_idx
    ON identity_schema.user_provisioning_audit (branch_id, occurred_at);

-- Audit append-only trigger
CREATE OR REPLACE FUNCTION identity_schema.prevent_user_provisioning_audit_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'User provisioning audit records are append-only';
END;
$$;

CREATE TRIGGER user_provisioning_audit_append_only
    BEFORE UPDATE OR DELETE ON identity_schema.user_provisioning_audit
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.prevent_user_provisioning_audit_mutation();

-- Grants
GRANT SELECT, INSERT, UPDATE ON identity_schema.user_provisioning_request
    TO identity_service_provisioner;
GRANT SELECT, INSERT ON identity_schema.user_provisioning_idempotency_record
    TO identity_service_provisioner;
GRANT SELECT, INSERT, UPDATE ON identity_schema.user_provisioning_step
    TO identity_service_provisioner;
GRANT SELECT, INSERT ON identity_schema.user_provisioning_audit
    TO identity_service_provisioner;
