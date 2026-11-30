CREATE OR REPLACE FUNCTION identity_schema.prevent_provisioning_approval_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Provisioning approvals are immutable';
END;
$$;

CREATE TRIGGER provisioning_approval_immutable
    BEFORE UPDATE OR DELETE ON identity_schema.provisioning_approval
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.prevent_provisioning_approval_mutation();

REVOKE UPDATE ON identity_schema.provisioning_approval
FROM identity_service_provisioner;

CREATE OR REPLACE FUNCTION identity_schema.validate_provisioning_request_status()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.status = OLD.status THEN
        RETURN NEW;
    END IF;

    IF (OLD.status = 'PENDING_APPROVAL'
            AND NEW.status IN ('APPROVED', 'REJECTED', 'CANCELLED'))
        OR (OLD.status = 'APPROVED'
            AND NEW.status IN ('APPLYING', 'CANCELLED'))
        OR (OLD.status = 'APPLYING'
            AND NEW.status IN ('COMPLETED', 'FAILED', 'PARTIAL'))
        OR (OLD.status IN ('FAILED', 'PARTIAL')
            AND NEW.status IN ('APPLYING', 'CANCELLED')) THEN
        RETURN NEW;
    END IF;

    RAISE EXCEPTION 'Invalid provisioning request status transition: % -> %',
        OLD.status, NEW.status;
END;
$$;

CREATE TRIGGER provisioning_request_status_transition
    BEFORE UPDATE OF status ON identity_schema.provisioning_request
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.validate_provisioning_request_status();
