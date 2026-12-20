-- ADR 0108. Legacy observations stay unranked.
ALTER TABLE forward_evidence ADD COLUMN selection jsonb;
COMMENT ON COLUMN forward_evidence.selection IS 'Versioned shadow ranking frozen with the original prediction. No account data or execution authority.';
