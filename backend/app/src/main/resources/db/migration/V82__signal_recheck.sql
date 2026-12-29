-- ADR-0170: ideas scored on testnet prices, or across hours the app was off, are scored once more.
CREATE TABLE signal_recheck (
    signal_id     BIGINT      NOT NULL PRIMARY KEY REFERENCES signal (id),
    rechecked_at  TIMESTAMPTZ,
    first_result  JSONB
);

COMMENT ON TABLE signal_recheck IS
  'Why: until ADR-0170 an idea was followed on testnet prices and lost what happened while the app '
  'was off, so many results were wrong. Every idea from before is listed here and scored once more '
  'from real-market candles. The first result is kept, so a correction can be checked or undone.';
COMMENT ON COLUMN signal_recheck.rechecked_at IS 'When it was scored again; NULL while waiting.';
COMMENT ON COLUMN signal_recheck.first_result IS
  'The signal''s tracking columns and steps before the correction; NULL when the result was right.';

INSERT INTO signal_recheck (signal_id) SELECT id FROM signal;
