-- The provisioner completes idempotency reservations by storing the final JSON response.
-- V14 granted INSERT/SELECT only, while JdbcUserProvisioningRepository.completeIdempotency
-- requires UPDATE. Add the missing least-privilege table grant.
GRANT SELECT, INSERT, UPDATE ON identity_schema.user_provisioning_idempotency_record
    TO identity_service_provisioner;
