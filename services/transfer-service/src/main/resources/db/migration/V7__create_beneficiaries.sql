CREATE TABLE transfer_schema.beneficiary (
    beneficiary_id UUID PRIMARY KEY,
    owner_subject VARCHAR(255) NOT NULL,
    nickname VARCHAR(120) NOT NULL CHECK (length(btrim(nickname)) > 0),
    beneficiary_type VARCHAR(16) NOT NULL CHECK (beneficiary_type IN ('INTERNAL', 'INTERBANK')),
    destination_reference VARCHAR(255) NOT NULL CHECK (length(btrim(destination_reference)) > 0),
    bank_code VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX beneficiary_owner_idx
    ON transfer_schema.beneficiary (owner_subject, created_at DESC);

GRANT SELECT, INSERT, UPDATE, DELETE ON transfer_schema.beneficiary TO transfer_service_app;
