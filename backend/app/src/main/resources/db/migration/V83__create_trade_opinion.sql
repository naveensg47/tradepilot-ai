-- ADR-0175 (Naveen, 2026-12-29): trades taken on fixed rules show what the AI thinks of them; the rule
-- alone decides.

CREATE TABLE trade_opinion (
    trade_id          BIGINT      PRIMARY KEY REFERENCES trade (id),
    given_at          TIMESTAMPTZ NOT NULL,
    by_ai             BOOLEAN     NOT NULL,
    verdict           TEXT,
    in_favour         TEXT,
    against           TEXT,
    watch             TEXT,
    unavailable       TEXT,
    facts             TEXT        NOT NULL,
    prompt_version    TEXT        NOT NULL,
    ai_model          TEXT,
    ai_input_tokens   BIGINT      NOT NULL DEFAULT 0,
    ai_output_tokens  BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT trade_opinion_ai_ck CHECK (
        NOT by_ai OR (verdict IS NOT NULL AND in_favour IS NOT NULL AND against IS NOT NULL
                      AND watch IS NOT NULL)),
    CONSTRAINT trade_opinion_verdict_ck CHECK (verdict IN ('AGREES', 'UNSURE', 'DISAGREES'))
);

CREATE INDEX trade_opinion_given_idx ON trade_opinion (given_at);

COMMENT ON TABLE trade_opinion IS
  'Why: strategies, multi-day trades, the sideways trial and the news trade follow a fixed rule and '
  'never ask the AI, but the trader wants to read what it thinks of them. One row per such trade '
  'keeps the opinion given just after the entry. Nothing that trades reads this table. Its tokens '
  'count in the daily AI cap (ADR-0175).';
COMMENT ON COLUMN trade_opinion.given_at IS 'When the AI was asked last.';
COMMENT ON COLUMN trade_opinion.unavailable IS 'Why the AI could not answer; NULL when it did.';
COMMENT ON COLUMN trade_opinion.facts IS 'The facts the AI was given, for the audit.';
