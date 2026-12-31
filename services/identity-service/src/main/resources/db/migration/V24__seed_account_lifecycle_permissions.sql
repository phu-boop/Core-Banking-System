-- ============================================================
-- V24: Account Lifecycle Permissions (Block / Unblock / Close)
-- Preserves immutable BANK_TELLER / BRANCH_MANAGER v1, v2 & v3.
-- No role_assignment rows are seeded automatically.
-- ============================================================

INSERT INTO identity_schema.permission_catalog (permission_code, status, description)
VALUES
    ('account-lifecycle:request',
     'ACTIVE',
     'Submit an account block, unblock, or close request in the caller''s branch'),
    ('account-lifecycle:approve',
     'ACTIVE',
     'Approve or reject an account lifecycle request in the caller''s branch'),
    ('account-lifecycle:read',
     'ACTIVE',
     'Read account lifecycle requests and status in the caller''s branch')
ON CONFLICT (permission_code) DO NOTHING;

-- ---- BANK_TELLER v4 ----

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000007',
    'BANK_TELLER',
    4,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BANK_TELLER' AND version = 4
);

INSERT INTO identity_schema.role_version_permission (role_version_id, permission_code)
SELECT rv.role_version_id, p.permission_code
FROM identity_schema.role_version rv
CROSS JOIN (
    VALUES
        ('user-provisioning:request'),
        ('user-provisioning:read'),
        ('account-opening:request'),
        ('account-opening:read'),
        ('account-lifecycle:request'),
        ('account-lifecycle:read'),
        ('party:lookup'),
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BANK_TELLER'
  AND rv.version = 4
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status       = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BANK_TELLER'
  AND version   = 4
  AND status    = 'DRAFT';

-- ---- BRANCH_MANAGER v4 ----

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000008',
    'BRANCH_MANAGER',
    4,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BRANCH_MANAGER' AND version = 4
);

INSERT INTO identity_schema.role_version_permission (role_version_id, permission_code)
SELECT rv.role_version_id, p.permission_code
FROM identity_schema.role_version rv
CROSS JOIN (
    VALUES
        ('user-provisioning:approve'),
        ('user-provisioning:read'),
        ('account-opening:approve'),
        ('account-opening:read'),
        ('account-lifecycle:approve'),
        ('account-lifecycle:read'),
        ('party:lookup'),
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BRANCH_MANAGER'
  AND rv.version = 4
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status       = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BRANCH_MANAGER'
  AND version   = 4
  AND status    = 'DRAFT';
