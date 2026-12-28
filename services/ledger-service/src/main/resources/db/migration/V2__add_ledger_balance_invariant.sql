CREATE OR REPLACE FUNCTION ledger_schema.check_journal_balance()
RETURNS TRIGGER AS $$
DECLARE
    v_debit NUMERIC;
    v_credit NUMERIC;
BEGIN
    SELECT COALESCE(SUM(CASE WHEN side = 'DEBIT' THEN amount ELSE 0 END), 0),
           COALESCE(SUM(CASE WHEN side = 'CREDIT' THEN amount ELSE 0 END), 0)
    INTO v_debit, v_credit
    FROM ledger_schema.journal_entry
    WHERE journal_id = NEW.journal_id;
    IF v_debit <> v_credit THEN
        RAISE EXCEPTION 'Unbalanced journal %: debit=% credit=%', NEW.journal_id, v_debit, v_credit;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER journal_balance_check
    AFTER INSERT OR UPDATE ON ledger_schema.journal_entry
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION ledger_schema.check_journal_balance();
