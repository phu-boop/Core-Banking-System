-- ============================================================
-- V23: Branch-Scoped Customer Lookup Permission (party:lookup)
-- Preserves party:read strictly for SELF scope (V12 semantics)
-- and preserves immutable BANK_TELLER / BRANCH_MANAGER v1 & v2.
-- No role_assignment rows are seeded automatically.
-- ============================================================

INSERT INTO identity_schema.permission_catalog (permission_code, status, description)
VALUES (
    'party:lookup',
    'ACTIVE',
    'Search minimal customer summaries managed by the caller''s assigned branch'
)
ON CONFLICT (permission_code) DO NOTHING;

-- ---- BANK_TELLER v3 ----

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000005',
    'BANK_TELLER',
    3,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BANK_TELLER' AND version = 3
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
        ('party:lookup'),
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BANK_TELLER'
  AND rv.version = 3
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status       = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BANK_TELLER'
  AND version   = 3
  AND status    = 'DRAFT';

-- ---- BRANCH_MANAGER v3 ----

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000006',
    'BRANCH_MANAGER',
    3,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BRANCH_MANAGER' AND version = 3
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
        ('party:lookup'),
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BRANCH_MANAGER'
  AND rv.version = 3
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status       = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BRANCH_MANAGER'
  AND version   = 3
  AND status    = 'DRAFT';
