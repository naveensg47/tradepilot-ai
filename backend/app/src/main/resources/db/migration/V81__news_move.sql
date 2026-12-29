-- News trades (ADR-0168): their switch, what was seen at each release, and an exit plan that closes
-- a trade after two hours.

CREATE TABLE news_move_switch (
    id            SMALLINT    PRIMARY KEY DEFAULT 1,
    enabled       BOOLEAN     NOT NULL,
    parked_itself BOOLEAN     NOT NULL DEFAULT FALSE,
    changed_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT news_move_switch_single_row_ck CHECK (id = 1)
);

COMMENT ON TABLE news_move_switch IS
  'Why: news trades can be parked by the trader, or park themselves after losing too much, and that '
  'must survive a restart. One row; no row means the configured start value. Losses before '
  'changed_at no longer count toward parking.';

CREATE TABLE news_move_reading (
    released_at  TIMESTAMPTZ PRIMARY KEY,
    kind         TEXT        NOT NULL,
    price_before NUMERIC,
    price_after  NUMERIC,
    move_pct     NUMERIC,
    traded       BOOLEAN     NOT NULL,
    note         TEXT        NOT NULL
);

COMMENT ON TABLE news_move_reading IS
  'Why: about two releases a month are traded, so the trader must be able to see what happened at '
  'each one, also when nothing was traded and why. One row per release.';

ALTER TABLE trade_management
    DROP CONSTRAINT trade_management_exit_plan_ck,
    ADD CONSTRAINT trade_management_exit_plan_ck
        CHECK (exit_plan IN ('STANDARD', 'FIXED', 'FIXED_BREAK_EVEN', 'MULTI_DAY', 'RANGE_TRIAL',
                             'NEWS_FIRST_MOVE'));

COMMENT ON COLUMN trade_management.exit_plan IS
  'Exit rules of the trade: STANDARD, FIXED or FIXED_BREAK_EVEN for an adopted strategy (ADR-0031), '
  'MULTI_DAY for a multi-day breakout, whose stop and target stay as placed, also over a weekend '
  '(ADR-0130), RANGE_TRIAL for the sideways trial, which is closed after a day at the latest '
  '(ADR-0146), NEWS_FIRST_MOVE for a news trade, closed after two hours at the latest (ADR-0168).';
