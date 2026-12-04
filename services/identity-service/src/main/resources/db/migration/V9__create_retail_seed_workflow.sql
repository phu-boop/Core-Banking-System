CREATE TABLE identity_schema.retail_seed_run (
    run_id UUID PRIMARY KEY,
    seed_code VARCHAR(32) NOT NULL CHECK (seed_code = 'DEMO-CUST-001'),
    actor_subject TEXT NOT NULL CHECK (length(actor_subject) > 0),
    idempotency_key TEXT NOT NULL CHECK (length(idempotency_key) BETWEEN 1 AND 128),
    payload_hash TEXT NOT NULL CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    reason TEXT NOT NULL CHECK (length(reason) > 0),
    ticket_reference TEXT NOT NULL CHECK (length(ticket_reference) > 0),
    status VARCHAR(32) NOT NULL CHECK (
        status IN ('PREPARING', 'PARTIAL', 'PENDING_ROLE_ASSIGNMENT',
                   'READY_TO_COMPLETE', 'COMPLETED')
    ),
    identity_user_id UUID NOT NULL UNIQUE,
    party_id UUID,
    keycloak_user_id UUID UNIQUE,
    account_id UUID UNIQUE,
    role_request_id UUID UNIQUE
        REFERENCES identity_schema.provisioning_request (request_id) ON DELETE RESTRICT,
    role_payload_hash TEXT CHECK (
        role_payload_hash IS NULL OR role_payload_hash ~ '^[0-9a-f]{64}$'
    ),
    last_error_code VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT retail_seed_actor_idempotency_unique
        UNIQUE (actor_subject, idempotency_key),
    CONSTRAINT retail_seed_role_request_pair
        CHECK ((role_request_id IS NULL) = (role_payload_hash IS NULL))
);

CREATE INDEX retail_seed_status_updated_idx
    ON identity_schema.retail_seed_run (status, updated_at);

CREATE FUNCTION identity_schema.protect_retail_seed_run()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Retail seed runs cannot be deleted';
    END IF;

    IF NEW.run_id IS DISTINCT FROM OLD.run_id
            OR NEW.seed_code IS DISTINCT FROM OLD.seed_code
            OR NEW.actor_subject IS DISTINCT FROM OLD.actor_subject
            OR NEW.idempotency_key IS DISTINCT FROM OLD.idempotency_key
            OR NEW.payload_hash IS DISTINCT FROM OLD.payload_hash
            OR NEW.reason IS DISTINCT FROM OLD.reason
            OR NEW.ticket_reference IS DISTINCT FROM OLD.ticket_reference
            OR NEW.identity_user_id IS DISTINCT FROM OLD.identity_user_id
            OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
        RAISE EXCEPTION 'Retail seed request fields are immutable';
    END IF;

    IF OLD.status = 'COMPLETED' AND NEW.status <> 'COMPLETED' THEN
        RAISE EXCEPTION 'Completed Retail seed runs are immutable';
    END IF;

    IF NEW.status IS DISTINCT FROM OLD.status AND NOT (
            (OLD.status = 'PREPARING'
                AND NEW.status IN ('PARTIAL', 'PENDING_ROLE_ASSIGNMENT', 'READY_TO_COMPLETE'))
            OR (OLD.status = 'PARTIAL'
                AND NEW.status IN ('PREPARING', 'PARTIAL',
                                   'PENDING_ROLE_ASSIGNMENT', 'READY_TO_COMPLETE'))
            OR (OLD.status = 'PENDING_ROLE_ASSIGNMENT'
                AND NEW.status IN ('PREPARING', 'PARTIAL',
                                   'PENDING_ROLE_ASSIGNMENT', 'READY_TO_COMPLETE'))
            OR (OLD.status = 'READY_TO_COMPLETE'
                AND NEW.status IN ('PREPARING', 'PARTIAL', 'COMPLETED', 'READY_TO_COMPLETE'))
    ) THEN
        RAISE EXCEPTION 'Invalid Retail seed status transition';
    END IF;

    IF NEW.status = 'COMPLETED'
            AND (NEW.party_id IS NULL OR NEW.keycloak_user_id IS NULL
                 OR NEW.account_id IS NULL OR NEW.role_request_id IS NULL) THEN
        RAISE EXCEPTION 'Retail seed cannot complete before all references are recorded';
    END IF;

    IF (OLD.party_id IS NOT NULL AND NEW.party_id IS DISTINCT FROM OLD.party_id)
            OR (OLD.keycloak_user_id IS NOT NULL
                AND NEW.keycloak_user_id IS DISTINCT FROM OLD.keycloak_user_id)
            OR (OLD.account_id IS NOT NULL AND NEW.account_id IS DISTINCT FROM OLD.account_id)
            OR (OLD.role_request_id IS NOT NULL
                AND NEW.role_request_id IS DISTINCT FROM OLD.role_request_id)
            OR (OLD.role_payload_hash IS NOT NULL
                AND NEW.role_payload_hash IS DISTINCT FROM OLD.role_payload_hash) THEN
        RAISE EXCEPTION 'Retail seed stage references are immutable';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER retail_seed_run_immutable
    BEFORE UPDATE OR DELETE ON identity_schema.retail_seed_run
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.protect_retail_seed_run();

GRANT SELECT, INSERT, UPDATE ON identity_schema.retail_seed_run
    TO identity_service_provisioner;
GRANT INSERT ON identity_schema.user_identity
    TO identity_service_provisioner;
