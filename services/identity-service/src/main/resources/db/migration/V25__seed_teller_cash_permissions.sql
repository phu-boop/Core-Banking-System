-- ============================================================
-- V25: Teller Cash Operations Permissions
-- Preserves immutable BANK_TELLER / BRANCH_MANAGER v1–v4.
-- No role_assignment rows are seeded automatically.
-- ============================================================

INSERT INTO identity_schema.permission_catalog (permission_code, status, description)
VALUES
    ('cash:deposit',
     'ACTIVE',
     'Submit a teller cash deposit in the caller''s branch'),
    ('cash:withdrawal',
     'ACTIVE',
     'Submit a teller cash withdrawal in the caller''s branch'),
    ('cash:approve',
     'ACTIVE',
     'Approve or reject a cash withdrawal above the maker-checker threshold in the caller''s branch'),
    ('cash:read',
     'ACTIVE',
     'Read branch-scoped cash transactions and reconcile unknown outcomes'),
    ('receipt:read',
     'ACTIVE',
     'Read official cash receipts issued for posted transactions in the caller''s branch'),
    ('receipt:reprint',
     'ACTIVE',
     'Reprint an official cash receipt with immutable audit attribution')
ON CONFLICT (permission_code) DO NOTHING;

-- ---- BANK_TELLER v5 ----

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000009',
    'BANK_TELLER',
    5,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BANK_TELLER' AND version = 5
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
        ('cash:deposit'),
        ('cash:withdrawal'),
        ('cash:read'),
        ('receipt:read'),
        ('receipt:reprint'),
        ('party:lookup'),
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BANK_TELLER'
  AND rv.version = 5
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status       = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BANK_TELLER'
  AND version   = 5
  AND status    = 'DRAFT';

-- ---- BRANCH_MANAGER v5 ----

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000010',
    'BRANCH_MANAGER',
    5,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BRANCH_MANAGER' AND version = 5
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
        ('cash:approve'),
        ('cash:read'),
        ('receipt:read'),
        ('receipt:reprint'),
        ('party:lookup'),
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BRANCH_MANAGER'
  AND rv.version = 5
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status       = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BRANCH_MANAGER'
  AND version   = 5
  AND status    = 'DRAFT';
