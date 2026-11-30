ALTER TABLE corporate_schema.membership
    ADD COLUMN user_id UUID;

CREATE INDEX membership_user_lookup_idx
    ON corporate_schema.membership (organization_id, user_id, role_code, status);

CREATE UNIQUE INDEX membership_active_user_unique_idx
    ON corporate_schema.membership (organization_id, user_id, role_code)
    WHERE status = 'ACTIVE' AND user_id IS NOT NULL;
