CREATE TABLE cash_schema.cash_drawers (
    drawer_id UUID PRIMARY KEY,
    branch_id UUID NOT NULL UNIQUE,
    gl_account_id UUID NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'VND',
    status VARCHAR(16) NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE cash_schema.cash_transactions (
    transaction_id UUID PRIMARY KEY,
    operation_key VARCHAR(128) NOT NULL UNIQUE,
    branch_id UUID NOT NULL,
    drawer_id UUID NOT NULL REFERENCES cash_schema.cash_drawers(drawer_id),
    account_id UUID NOT NULL,
    masked_account_number VARCHAR(32) NOT NULL,
    type VARCHAR(16) NOT NULL CHECK (type IN ('DEPOSIT', 'WITHDRAWAL')),
    amount NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(24) NOT NULL CHECK (status IN (
        'PENDING_APPROVAL', 'REJECTED', 'PROCESSING', 'UNKNOWN', 'POSTED', 'FAILED'
    )),
    maker_user_id UUID NOT NULL,
    checker_user_id UUID,
    ledger_journal_id UUID,
    reference_note VARCHAR(255),
    rejection_reason VARCHAR(512),
    correlation_id VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    posted_at TIMESTAMPTZ
);

CREATE INDEX idx_cash_transactions_branch_created
    ON cash_schema.cash_transactions(branch_id, created_at DESC);
CREATE INDEX idx_cash_transactions_branch_status
    ON cash_schema.cash_transactions(branch_id, status);

CREATE TABLE cash_schema.cash_idempotency (
    idempotency_key VARCHAR(128) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    branch_id UUID NOT NULL,
    operation VARCHAR(32) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    transaction_id UUID NOT NULL REFERENCES cash_schema.cash_transactions(transaction_id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (idempotency_key, actor_subject, branch_id, operation)
);

CREATE TABLE cash_schema.cash_receipts (
    receipt_id UUID PRIMARY KEY,
    receipt_number VARCHAR(64) NOT NULL UNIQUE,
    transaction_id UUID NOT NULL UNIQUE REFERENCES cash_schema.cash_transactions(transaction_id),
    branch_id UUID NOT NULL,
    reprint_count INT NOT NULL DEFAULT 0,
    snapshot_json TEXT NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE cash_schema.cash_audit (
    audit_id UUID PRIMARY KEY,
    transaction_id UUID NOT NULL REFERENCES cash_schema.cash_transactions(transaction_id),
    branch_id UUID NOT NULL,
    actor_user_id UUID,
    action VARCHAR(32) NOT NULL,
    result VARCHAR(32) NOT NULL,
    detail VARCHAR(512),
    correlation_id VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_cash_audit_transaction
    ON cash_schema.cash_audit(transaction_id, created_at);
