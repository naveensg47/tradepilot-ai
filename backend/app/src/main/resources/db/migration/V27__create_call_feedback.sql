-- Trader feedback on AI calls (ADR-0046): a thumbs up or down and a short note on any market read
-- of the AI. The notes go into the AI's next reads on that instrument and into the nightly review,
-- so the trader's eye teaches the autopilot without any fixed rule.

CREATE TABLE call_feedback (
    analysis_run_id  BIGINT      PRIMARY KEY REFERENCES analysis_run (id) ON DELETE CASCADE,
    verdict          TEXT        NOT NULL,
    note             TEXT,
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT call_feedback_verdict_ck CHECK (verdict IN ('GOOD', 'BAD')),
    CONSTRAINT call_feedback_note_len_ck CHECK (note IS NULL OR char_length(note) <= 500)
);

CREATE INDEX call_feedback_updated_idx ON call_feedback (updated_at DESC);

COMMENT ON TABLE call_feedback IS
  'Why: the trader can judge a call better than the scorecard alone (a lucky win, a sound loss, a '
  'missed level). One row per market read: a thumbs up or down and a short note, read by the AI at '
  'its next reads and by the nightly review. Changing the feedback overwrites the row.';
COMMENT ON COLUMN call_feedback.verdict IS 'GOOD (thumbs up) or BAD (thumbs down).';
COMMENT ON COLUMN call_feedback.note IS 'The trader''s own words, at most 500 characters; optional.';
COMMENT ON COLUMN call_feedback.updated_at IS 'When the feedback was last given or changed.';
