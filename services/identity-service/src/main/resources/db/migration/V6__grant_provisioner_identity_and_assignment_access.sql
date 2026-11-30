GRANT SELECT ON
    identity_schema.user_identity,
    identity_schema.permission_catalog,
    identity_schema.role_catalog,
    identity_schema.role_version,
    identity_schema.role_version_permission,
    identity_schema.role_assignment
TO identity_service_provisioner;

GRANT INSERT, UPDATE ON identity_schema.role_assignment
TO identity_service_provisioner;
