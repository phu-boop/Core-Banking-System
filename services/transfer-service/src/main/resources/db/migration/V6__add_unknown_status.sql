-- Add UNKNOWN to allowed transfer statuses.
-- The retail_transfer.status column is VARCHAR(16) NOT NULL with no CHECK constraint
-- (see V3__create_retail_transfer_tables.sql), so no constraint modification is needed.
-- This migration is a safe no-op that documents the introduction of the UNKNOWN status.
DO $$
BEGIN
    -- If a check constraint on status exists, drop and re-create it to include UNKNOWN.
    IF EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = 'transfer_schema'
          AND t.relname = 'retail_transfer'
          AND c.contype = 'c'
          AND c.conname LIKE '%status%'
    ) THEN
        EXECUTE (
            SELECT 'ALTER TABLE transfer_schema.retail_transfer DROP CONSTRAINT ' || c.conname
            FROM pg_constraint c
            JOIN pg_class t ON t.oid = c.conrelid
            JOIN pg_namespace n ON n.oid = t.relnamespace
            WHERE n.nspname = 'transfer_schema'
              AND t.relname = 'retail_transfer'
              AND c.contype = 'c'
              AND c.conname LIKE '%status%'
            LIMIT 1
        );
        ALTER TABLE transfer_schema.retail_transfer
            ADD CONSTRAINT retail_transfer_status_check
            CHECK (status IN (
                'ACCEPTED', 'PROCESSING', 'UNKNOWN', 'SETTLED', 'FAILED',
                'PENDING_APPROVAL', 'APPROVED', 'REJECTED',
                'EXECUTION_REQUESTED', 'PENDING_INTERBANK',
                'UNRESOLVED_INTERBANK', 'INTERBANK_SETTLED', 'INTERBANK_FAILED'
            ));
    END IF;
END $$;
