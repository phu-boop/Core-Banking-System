-- Composite index for branch-scoped customer lookup (GET /v1/customers?branchId=...)
CREATE INDEX IF NOT EXISTS party_branch_lookup_idx
    ON party_schema.party (managing_branch_id, status, party_type, created_at DESC)
    WHERE managing_branch_id IS NOT NULL;
