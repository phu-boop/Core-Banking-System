ALTER TABLE identity_schema.authorization_grant
    DROP CONSTRAINT authorization_grant_scope_type_check;
ALTER TABLE identity_schema.authorization_grant
    ADD CONSTRAINT authorization_grant_scope_type_check
        CHECK (scope_type IN ('SELF', 'ACCOUNT', 'ORGANIZATION', 'BRANCH'));

ALTER TABLE identity_schema.role_assignment
    DROP CONSTRAINT role_assignment_scope_type_check;
ALTER TABLE identity_schema.role_assignment
    ADD CONSTRAINT role_assignment_scope_type_check
        CHECK (scope_type IN ('SELF', 'ACCOUNT', 'ORGANIZATION', 'BRANCH'));

UPDATE identity_schema.permission_catalog
SET status = 'ACTIVE',
    description = 'Submit an internal retail transfer with a SELF-scoped grant'
WHERE permission_code = 'transfer:submit'
  AND status = 'PENDING_IMPLEMENTATION';

UPDATE identity_schema.permission_catalog
SET status = 'ACTIVE',
    description = 'Read a Branch with a BRANCH-scoped grant'
WHERE permission_code = 'branch:read'
  AND status = 'PENDING_IMPLEMENTATION';

UPDATE identity_schema.role_version
SET status = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_version_id = '10000000-0000-4000-8000-00000000000b'
  AND status = 'DRAFT';

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
VALUES
    ('10000000-0000-4000-8000-00000000000c',
        'RETAIL_CUSTOMER', 3, 'DRAFT', 'SYSTEM:FLYWAY_SEED')
ON CONFLICT (role_code, version) DO NOTHING;

INSERT INTO identity_schema.role_version_permission (role_version_id, permission_code)
VALUES ('10000000-0000-4000-8000-00000000000c', 'branch:read')
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_version_id = '10000000-0000-4000-8000-00000000000c'
  AND status = 'DRAFT';
