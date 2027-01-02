ALTER TABLE transfer_schema.scheduled_transfer
    ADD COLUMN IF NOT EXISTS processing_branch_id UUID,
    ADD COLUMN IF NOT EXISTS last_executed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS last_transfer_id UUID,
    ADD COLUMN IF NOT EXISTS last_error VARCHAR(255),
    ADD COLUMN IF NOT EXISTS locked_until TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS attempt_count INT NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS scheduled_transfer_due_idx
    ON transfer_schema.scheduled_transfer (next_run_date ASC, created_at ASC)
    WHERE status = 'ACTIVE';
