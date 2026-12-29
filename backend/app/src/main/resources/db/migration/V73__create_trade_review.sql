-- ADR-0135 (Naveen, 2026-12-25): after every closed trade the autopilot says what went right, what
-- went wrong and what it learned.

CREATE TABLE trade_review (
    id                BIGSERIAL   PRIMARY KEY,
    trade_id          BIGINT      NOT NULL UNIQUE REFERENCES trade (id),
    reviewed_at       TIMESTAMPTZ NOT NULL,
    attempts          INTEGER     NOT NULL DEFAULT 1,
    by_ai             BOOLEAN     NOT NULL,
    cause             TEXT,
    went_right        TEXT,
    went_wrong        TEXT,
    lesson            TEXT,
    unavailable       TEXT,
    best_points       NUMERIC,
    worst_points      NUMERIC,
    after_target1     BOOLEAN,
    after_best        NUMERIC,
    after_worst       NUMERIC,
    followed_at       TIMESTAMPTZ,
    facts             TEXT        NOT NULL,
    prompt_version    TEXT        NOT NULL,
    ai_model          TEXT,
    ai_input_tokens   BIGINT      NOT NULL DEFAULT 0,
    ai_output_tokens  BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT trade_review_ai_ck CHECK (
        NOT by_ai OR (cause IS NOT NULL AND went_right IS NOT NULL AND went_wrong IS NOT NULL
                      AND lesson IS NOT NULL)),
    CONSTRAINT trade_review_cause_ck CHECK (cause IN (
        'WORKED_AS_PLANNED', 'LUCKY_WIN', 'NORMAL_LOSS', 'WRONG_DIRECTION', 'BAD_TIMING',
        'STOP_TOO_CLOSE', 'TARGET_TOO_FAR', 'LEFT_TOO_EARLY', 'NEWS_MOVE', 'COSTS_ATE_IT'))
);

CREATE INDEX trade_review_reviewed_idx ON trade_review (reviewed_at);
CREATE INDEX trade_review_unfollowed_idx ON trade_review (trade_id) WHERE followed_at IS NULL;

COMMENT ON TABLE trade_review IS
  'Why: the autopilot should learn from each trade it closes. One row per closed trade keeps what '
  'the AI thinks went right and wrong, the main cause and one lesson, next to what the price really '
  'did during the trade and in the hours after it. The next market reads see the latest lessons and '
  'the causes that keep repeating. Its tokens count in the daily AI cap (ADR-0135).';
COMMENT ON COLUMN trade_review.attempts IS
  'How often the AI was asked; a review it could not write is tried again later.';
COMMENT ON COLUMN trade_review.unavailable IS 'Why the AI could not write it; NULL when it did.';
COMMENT ON COLUMN trade_review.best_points IS
  'Furthest the price went in the trade''s favour while it was open, in points from the entry.';
COMMENT ON COLUMN trade_review.worst_points IS
  'Furthest the price went against the trade while it was open, in points from the entry.';
COMMENT ON COLUMN trade_review.after_target1 IS
  'Whether the price reached the first target in the hours after the exit; NULL until followed.';
COMMENT ON COLUMN trade_review.after_best IS
  'Furthest the price went the trade''s way after the exit, in points from the exit.';
COMMENT ON COLUMN trade_review.after_worst IS
  'Furthest the price went the other way after the exit, before the first target if that came, in '
  'points from the exit.';
COMMENT ON COLUMN trade_review.facts IS 'The facts the AI was given, for the audit.';
