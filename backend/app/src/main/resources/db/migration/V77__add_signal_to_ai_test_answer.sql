-- ADR-0142: also ask the AI about past signals of found strategies, to learn whether its veto on
-- them helps.

ALTER TABLE ai_test_answer ADD COLUMN signal JSONB;

COMMENT ON COLUMN ai_test_answer.signal IS
  'For a question about a strategy''s signal: the strategy, its direction and what the trade made. '
  'NULL for a question about the AI''s own read.';
