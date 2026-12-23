DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM identity_schema.authorization_grant
        WHERE permission IN ('party:read', 'party:update')
    ) THEN
        RAISE EXCEPTION
            'Refusing to activate Party permissions while legacy grants exist; review and migrate them explicitly';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM identity_schema.role_assignment assignment
        JOIN identity_schema.role_version_permission permission
          ON permission.role_version_id = assignment.role_version_id
        WHERE assignment.status = 'ACTIVE'
          AND permission.permission_code IN ('party:read', 'party:update')
    ) THEN
        RAISE EXCEPTION
            'Refusing to activate Party permissions while active Role Assignments include them';
    END IF;
END;
$$;

UPDATE identity_schema.permission_catalog
SET status = 'ACTIVE',
    description = CASE permission_code
        WHEN 'party:read' THEN
            'Read only the Identity-mapped Party with a matching SELF grant'
        WHEN 'party:update' THEN
            'Update only the Identity-mapped Party with a matching SELF grant'
    END
WHERE permission_code IN ('party:read', 'party:update')
  AND status = 'PENDING_IMPLEMENTATION';
