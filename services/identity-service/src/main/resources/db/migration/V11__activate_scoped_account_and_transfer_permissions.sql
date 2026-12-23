DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM identity_schema.authorization_grant
        WHERE permission IN ('account:create', 'account:manage', 'transfer:read')
    ) THEN
        RAISE EXCEPTION
            'Refusing to activate account/transfer permissions while legacy grants exist; review and migrate them explicitly';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM identity_schema.role_assignment assignment
        JOIN identity_schema.role_version_permission permission
          ON permission.role_version_id = assignment.role_version_id
        WHERE assignment.status = 'ACTIVE'
          AND permission.permission_code IN ('account:create', 'account:manage', 'transfer:read')
    ) THEN
        RAISE EXCEPTION
            'Refusing to activate account/transfer permissions while active Role Assignments include them';
    END IF;
END;
$$;

UPDATE identity_schema.permission_catalog
SET status = 'ACTIVE',
    description = CASE permission_code
        WHEN 'account:create' THEN
            'Create an Account only for the Identity-mapped Party with a matching SELF grant'
        WHEN 'account:manage' THEN
            'Manage Account state only with an exact ACCOUNT-scoped grant'
        WHEN 'transfer:read' THEN
            'Read a corporate Transfer only with a matching ORGANIZATION-scoped grant'
    END
WHERE permission_code IN ('account:create', 'account:manage', 'transfer:read')
  AND status = 'PENDING_IMPLEMENTATION';
