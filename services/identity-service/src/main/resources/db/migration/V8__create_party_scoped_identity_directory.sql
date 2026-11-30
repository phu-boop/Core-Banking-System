CREATE TABLE identity_schema.identity_directory_party_access (
    access_id UUID PRIMARY KEY,
    operator_user_id UUID NOT NULL
        REFERENCES identity_schema.user_identity (user_id) ON DELETE RESTRICT,
    party_id UUID NOT NULL,
    status VARCHAR(8) NOT NULL CHECK (status IN ('ACTIVE', 'REVOKED')),
    granted_by TEXT NOT NULL CHECK (length(granted_by) > 0),
    reason TEXT NOT NULL CHECK (length(reason) > 0),
    ticket_reference TEXT NOT NULL CHECK (length(ticket_reference) > 0),
    granted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_by TEXT,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT identity_directory_party_access_revocation_check CHECK (
        (status = 'ACTIVE' AND revoked_by IS NULL AND revoked_at IS NULL)
        OR
        (status = 'REVOKED'
            AND revoked_by IS NOT NULL AND length(revoked_by) > 0
            AND revoked_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX identity_directory_party_access_active_unique
    ON identity_schema.identity_directory_party_access (operator_user_id, party_id)
    WHERE status = 'ACTIVE';

CREATE INDEX identity_directory_party_access_party_operator_idx
    ON identity_schema.identity_directory_party_access (party_id, operator_user_id)
    WHERE status = 'ACTIVE';

CREATE FUNCTION identity_schema.validate_identity_directory_party_access()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Identity directory access grants cannot be deleted';
    END IF;

    IF NEW.access_id IS DISTINCT FROM OLD.access_id
            OR NEW.operator_user_id IS DISTINCT FROM OLD.operator_user_id
            OR NEW.party_id IS DISTINCT FROM OLD.party_id
            OR NEW.granted_by IS DISTINCT FROM OLD.granted_by
            OR NEW.reason IS DISTINCT FROM OLD.reason
            OR NEW.ticket_reference IS DISTINCT FROM OLD.ticket_reference
            OR NEW.granted_at IS DISTINCT FROM OLD.granted_at THEN
        RAISE EXCEPTION 'Identity directory access grants are immutable';
    END IF;

    IF OLD.status <> 'ACTIVE' OR NEW.status <> 'REVOKED' THEN
        RAISE EXCEPTION 'Identity directory access can only be revoked';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER identity_directory_party_access_immutable
    BEFORE UPDATE OR DELETE ON identity_schema.identity_directory_party_access
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.validate_identity_directory_party_access();

GRANT SELECT ON identity_schema.identity_directory_party_access
    TO identity_service_app;
