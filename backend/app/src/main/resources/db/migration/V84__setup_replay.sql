-- ADR 0185. Keep original UTF-8 JSON text, including whitespace and key order.
-- Private like ai_read_facts. Only future setup attempts have a capture.
CREATE TABLE ai_read_replay (
    analysis_run_id BIGINT PRIMARY KEY REFERENCES ai_read_facts(analysis_run_id) ON DELETE CASCADE,
    envelope TEXT NOT NULL,
    sha256 TEXT NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    captured_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
REVOKE ALL ON ai_read_replay FROM PUBLIC;
COMMENT ON TABLE ai_read_replay IS
    'Why: keep the exact request sent to the AI for a stored read (ADR-0185). ai_read_facts keeps the market '
    'facts, but the wording and model settings change over time, so the question itself is kept to '
    'ask it again later. Private: it holds the trader''s limits and trade reviews.';
COMMENT ON COLUMN ai_read_replay.envelope IS
    'JSON text with one or two attempts (stronger model, usual model). Text, not JSONB, so no byte changes.';
COMMENT ON COLUMN ai_read_replay.sha256 IS 'Checksum of the envelope, to notice damage.';
COMMENT ON COLUMN ai_read_replay.captured_at IS 'When the row was written.';
