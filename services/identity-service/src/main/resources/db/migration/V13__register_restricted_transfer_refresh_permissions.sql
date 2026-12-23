DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM identity_schema.permission_catalog
        WHERE permission_code = 'transfer:approval:refresh'
          AND status <> 'RESTRICTED'
    ) THEN
        RAISE EXCEPTION
            'Refusing to register transfer approval refresh while its permission is not RESTRICTED';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM identity_schema.permission_catalog
        WHERE permission_code = 'payment:reconcile'
          AND status = 'RESTRICTED'
    ) THEN
        RAISE EXCEPTION
            'Refusing to rely on payment reconciliation while it is not RESTRICTED';
    END IF;
END;
$$;

INSERT INTO identity_schema.permission_catalog (permission_code, status, description)
VALUES (
    'transfer:approval:refresh',
    'RESTRICTED',
    'Refresh approval status through a separately controlled workflow'
)
ON CONFLICT (permission_code) DO NOTHING;
