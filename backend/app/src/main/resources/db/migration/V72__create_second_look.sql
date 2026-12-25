-- ADR-0134 (idea of 2026-12-25): the AI's second look at a waiting trade just before it is entered.

CREATE TABLE second_look (
    id                BIGSERIAL   PRIMARY KEY,
    ready_trade_id    BIGINT      NOT NULL UNIQUE REFERENCES ready_trade (id),
    symbol            TEXT        NOT NULL,
    direction         TEXT        NOT NULL,
    looked_at         TIMESTAMPTZ NOT NULL,
    entry_price       NUMERIC     NOT NULL,
    stop_price        NUMERIC     NOT NULL,
    target1_price     NUMERIC     NOT NULL,
    verdict           TEXT        NOT NULL,
    reason            TEXT        NOT NULL,
    waited_ms         BIGINT      NOT NULL,
    price_after       NUMERIC,
    prompt_version    TEXT        NOT NULL,
    ai_model          TEXT,
    ai_input_tokens   BIGINT      NOT NULL,
    ai_output_tokens  BIGINT      NOT NULL,
    cost_usd          NUMERIC     NOT NULL,
    outcome           TEXT,
    points            NUMERIC,
    settled_at        TIMESTAMPTZ,
    CONSTRAINT second_look_direction_ck CHECK (direction IN ('LONG', 'SHORT')),
    CONSTRAINT second_look_verdict_ck CHECK (verdict IN ('ENTER', 'SKIP', 'NO_ANSWER')),
    CONSTRAINT second_look_outcome_ck CHECK (outcome IN ('TARGET', 'STOP', 'RAN_OUT')),
    CONSTRAINT second_look_settled_ck CHECK (
        (outcome IS NULL) = (points IS NULL) AND (outcome IS NULL) = (settled_at IS NULL)),
    CONSTRAINT second_look_cost_ck CHECK (cost_usd >= 0)
);

CREATE INDEX second_look_looked_idx ON second_look (looked_at);
CREATE INDEX second_look_open_idx ON second_look (looked_at) WHERE outcome IS NULL;

COMMENT ON TABLE second_look IS
  'Why: before a waiting trade is entered the AI checks once whether its reason is still there. A '
  'skipped trade leaves no result of its own, so each look keeps the plan''s prices and is followed '
  'to the first target or the stop, entered or not; comparing the two shows whether skipping helps. '
  'Its tokens count in the daily AI cap, also after a restart (ADR-0134).';
COMMENT ON COLUMN second_look.verdict IS
  'ENTER the reason stands; SKIP it is gone; NO_ANSWER the AI was too slow or not available, so the '
  'trade was entered as planned.';
COMMENT ON COLUMN second_look.waited_ms IS 'How long the entry waited for the look.';
COMMENT ON COLUMN second_look.price_after IS 'Live price after the wait; NULL when unknown.';
COMMENT ON COLUMN second_look.outcome IS
  'TARGET first target came first; STOP the stop came first; RAN_OUT neither in the time followed; '
  'NULL while followed.';
COMMENT ON COLUMN second_look.points IS
  'Price points per unit won or lost leaving at the outcome, before costs.';
