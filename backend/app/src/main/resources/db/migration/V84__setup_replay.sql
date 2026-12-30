-- ADR 0185. Keep original UTF-8 JSON text, including whitespace and key order.
-- Private like ai_read_facts. Only future setup attempts have a capture.
CREATE TABLE ai_read_replay (
    analysis_run_id BIGINT PRIMARY KEY REFERENCES ai_read_facts(analysis_run_id) ON DELETE CASCADE,
    envelope TEXT NOT NULL,
    sha256 TEXT NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    captured_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
REVOKE ALL ON ai_read_replay FROM PUBLIC;
