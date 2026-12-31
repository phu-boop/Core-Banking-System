-- ============================================================
-- V22: Account Opening Permissions & BANK_TELLER / BRANCH_MANAGER v2
-- Implements docs/specs/account-opening/feature-spec.md (§8.1).
-- Preserves immutable v1 role versions created in V15.
-- No role_assignment rows are seeded automatically.
-- ============================================================

INSERT INTO identity_schema.permission_catalog (permission_code, status, description)
VALUES
    ('account-opening:request',
     'ACTIVE',
     'Submit a customer account opening request in the caller''s branch'),
    ('account-opening:approve',
     'ACTIVE',
     'Approve or reject a customer account opening request in the caller''s branch'),
    ('account-opening:read',
     'ACTIVE',
     'Read customer account opening requests and status in the caller''s branch')
ON CONFLICT (permission_code) DO NOTHING;

-- ---- BANK_TELLER v2 ----

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000003',
    'BANK_TELLER',
    2,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BANK_TELLER' AND version = 2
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
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BANK_TELLER'
  AND rv.version = 2
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status       = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BANK_TELLER'
  AND version   = 2
  AND status    = 'DRAFT';

-- ---- BRANCH_MANAGER v2 ----

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000004',
    'BRANCH_MANAGER',
    2,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BRANCH_MANAGER' AND version = 2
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
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BRANCH_MANAGER'
  AND rv.version = 2
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status       = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BRANCH_MANAGER'
  AND version   = 2
  AND status    = 'DRAFT';
