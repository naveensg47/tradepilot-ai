-- ADR-0140: keep everything the AI was shown with each live read. News, the order book and the
-- dollar at a moment cannot be fetched again later, so what is not saved can never be tested.

CREATE TABLE ai_read_facts (
    analysis_run_id BIGINT PRIMARY KEY REFERENCES analysis_run (id) ON DELETE CASCADE,
    facts           JSONB  NOT NULL
);

COMMENT ON TABLE ai_read_facts IS
  'Why: the exact facts the AI was shown at a live read (charts, news, order book, dollar, limits), '
  'so other instructions can be tested on the same facts later (ADR-0140). Apart from analysis_run '
  'because it is large and only tests read it.';
COMMENT ON COLUMN ai_read_facts.facts IS 'SetupRequest as JSON.';
