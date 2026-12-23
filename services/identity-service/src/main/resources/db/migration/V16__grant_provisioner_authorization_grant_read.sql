-- V16: Grant provisioner SELECT on authorization_grant
-- Required for UserProvisioningAuthorizationService to resolve branch grants
-- (user-provisioning:request, user-provisioning:approve, user-provisioning:read).

GRANT SELECT ON identity_schema.authorization_grant
    TO identity_service_provisioner;
