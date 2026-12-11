-- Nightly review (ADR-0042): each morning the autopilot reviews yesterday's calls, has the AI write
-- a few lessons and a short summary, and keeps them here. The lessons are shown to the AI at every
-- read that day; the report is shown to the trader; the tokens count in the daily AI budget.

CREATE TABLE daily_review (
    id                BIGSERIAL   PRIMARY KEY,
    review_date       DATE        NOT NULL UNIQUE,
    zone              TEXT        NOT NULL,
    window_start      TIMESTAMPTZ NOT NULL,
    window_end        TIMESTAMPTZ NOT NULL,
    calls             INTEGER     NOT NULL,
    wins              INTEGER     NOT NULL,
    losses            INTEGER     NOT NULL,
    net_points        NUMERIC     NOT NULL,
    summary           TEXT,
    lessons           TEXT        NOT NULL DEFAULT '',
    lessons_by_ai     BOOLEAN     NOT NULL,
    report            TEXT        NOT NULL,
    facts             TEXT        NOT NULL,
    ai_model          TEXT,
    ai_input_tokens   BIGINT      NOT NULL DEFAULT 0,
    ai_output_tokens  BIGINT      NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ NOT NULL,
    CONSTRAINT daily_review_counts_ck CHECK (calls >= 0 AND wins >= 0 AND losses >= 0)
);

CREATE INDEX daily_review_created_idx ON daily_review (created_at);

COMMENT ON TABLE daily_review IS
  'Why: the autopilot should get better every day. Each morning it reviews yesterday''s calls; the '
  'lessons are kept so the next reads can use them, the report so the trader can read it, and the '
  'AI tokens so the daily AI budget counts this call after a restart. One row per day.';
COMMENT ON COLUMN daily_review.review_date IS 'The day reviewed, in the trader''s time zone (zone).';
COMMENT ON COLUMN daily_review.lessons IS 'Lessons for the next reads, one per line.';
COMMENT ON COLUMN daily_review.lessons_by_ai IS 'TRUE when the AI wrote the lessons; FALSE when the code did (no key, budget used up, call failed).';
COMMENT ON COLUMN daily_review.report IS 'The morning report, ready to read.';
COMMENT ON COLUMN daily_review.facts IS 'The facts the AI was given, kept for the audit.';
