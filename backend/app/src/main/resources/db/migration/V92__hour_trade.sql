-- Trades at fixed hours (ADR-0209): the switch of gold's night return, and an exit plan that closes
-- its trade once the gold market has been open again for half an hour.

CREATE TABLE hour_trade_switch (
    id            SMALLINT    PRIMARY KEY DEFAULT 1,
    enabled       BOOLEAN     NOT NULL,
    parked_itself BOOLEAN     NOT NULL DEFAULT FALSE,
    changed_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT hour_trade_switch_single_row_ck CHECK (id = 1)
);

COMMENT ON TABLE hour_trade_switch IS
  'Why: gold''s night return can be parked by the trader, or park itself after losing too much, and '
  'that must survive a restart. One row; no row means the configured start value. Losses before '
  'changed_at no longer count toward parking.';

ALTER TABLE trade_management
    DROP CONSTRAINT trade_management_exit_plan_ck,
    ADD CONSTRAINT trade_management_exit_plan_ck
        CHECK (exit_plan IN ('STANDARD', 'FIXED', 'FIXED_BREAK_EVEN', 'MULTI_DAY', 'RANGE_TRIAL',
                             'NEWS_FIRST_MOVE', 'GOLD_NIGHT_RETURN'));

COMMENT ON COLUMN trade_management.exit_plan IS
  'Exit rules of the trade: STANDARD, FIXED or FIXED_BREAK_EVEN for an adopted strategy (ADR-0031), '
  'MULTI_DAY for a multi-day breakout, whose stop and target stay as placed, also over a weekend '
  '(ADR-0130), RANGE_TRIAL for the sideways trial, which is closed after a day at the latest '
  '(ADR-0146), NEWS_FIRST_MOVE for a news trade, closed after two hours at the latest (ADR-0168), '
  'GOLD_NIGHT_RETURN for gold''s night return, closed after 35 minutes at the latest (ADR-0209).';
