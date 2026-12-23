-- ============================================================
-- V15: User Provisioning Permissions, BANK_TELLER & BRANCH_MANAGER Role Versions
-- ============================================================

-- New permissions
INSERT INTO identity_schema.permission_catalog (permission_code, status, description)
VALUES
    ('user-provisioning:request',
     'ACTIVE',
     'Submit a user provisioning request for a customer in the caller''s branch'),
    ('user-provisioning:approve',
     'ACTIVE',
     'Approve or reject a user provisioning request in the caller''s branch'),
    ('user-provisioning:read',
     'ACTIVE',
     'Read user provisioning requests and status in the caller''s branch')
ON CONFLICT (permission_code) DO NOTHING;

-- ---- BANK_TELLER ----

INSERT INTO identity_schema.role_catalog
    (role_code, display_name, category, status, description)
VALUES
    ('BANK_TELLER', 'Bank Teller', 'BRANCH_STAFF', 'ACTIVE',
     'Branch teller / relationship manager role')
ON CONFLICT (role_code) DO UPDATE
    SET status = 'ACTIVE'
    WHERE identity_schema.role_catalog.status <> 'ACTIVE';

-- Insert BANK_TELLER v1 only if that (role_code, version) pair does not exist
INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000001',
    'BANK_TELLER',
    1,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BANK_TELLER' AND version = 1
);

-- Insert permissions for the BANK_TELLER v1 version (regardless of which UUID was used)
INSERT INTO identity_schema.role_version_permission (role_version_id, permission_code)
SELECT rv.role_version_id, p.permission_code
FROM identity_schema.role_version rv
CROSS JOIN (
    VALUES
        ('user-provisioning:request'),
        ('user-provisioning:read'),
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BANK_TELLER'
  AND rv.version = 1
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

-- Publish BANK_TELLER v1
UPDATE identity_schema.role_version
SET status      = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BANK_TELLER'
  AND version   = 1
  AND status    = 'DRAFT';

-- ---- BRANCH_MANAGER ----

INSERT INTO identity_schema.role_catalog
    (role_code, display_name, category, status, description)
VALUES
    ('BRANCH_MANAGER', 'Branch Manager', 'BRANCH_STAFF', 'ACTIVE',
     'Branch manager / operations approver role')
ON CONFLICT (role_code) DO UPDATE
    SET status = 'ACTIVE'
    WHERE identity_schema.role_catalog.status <> 'ACTIVE';

INSERT INTO identity_schema.role_version
    (role_version_id, role_code, version, status, created_by)
SELECT
    '20000000-0000-4000-8000-000000000002',
    'BRANCH_MANAGER',
    1,
    'DRAFT',
    'SYSTEM:FLYWAY_SEED'
WHERE NOT EXISTS (
    SELECT 1 FROM identity_schema.role_version
    WHERE role_code = 'BRANCH_MANAGER' AND version = 1
);

INSERT INTO identity_schema.role_version_permission (role_version_id, permission_code)
SELECT rv.role_version_id, p.permission_code
FROM identity_schema.role_version rv
CROSS JOIN (
    VALUES
        ('user-provisioning:approve'),
        ('user-provisioning:read'),
        ('branch:read')
) AS p(permission_code)
WHERE rv.role_code = 'BRANCH_MANAGER'
  AND rv.version = 1
  AND rv.status = 'DRAFT'
ON CONFLICT (role_version_id, permission_code) DO NOTHING;

UPDATE identity_schema.role_version
SET status      = 'PUBLISHED',
    published_by = 'SYSTEM:FLYWAY_SEED',
    published_at = CURRENT_TIMESTAMP
WHERE role_code = 'BRANCH_MANAGER'
  AND version   = 1
  AND status    = 'DRAFT';
