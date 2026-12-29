-- Multi-day breakouts (ADR-0130): the trader's switch, and exits that hold over the weekend.

CREATE TABLE multi_day_switch (
    id         SMALLINT    PRIMARY KEY DEFAULT 1,
    enabled    BOOLEAN     NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT multi_day_switch_single_row_ck CHECK (id = 1)
);

COMMENT ON TABLE multi_day_switch IS
  'Why: the trader can switch new multi-day trades off on the Trades page and the choice must '
  'survive a restart. One row; no row means the configured start value (on).';

ALTER TABLE trade_management
    DROP CONSTRAINT trade_management_exit_plan_ck,
    ADD CONSTRAINT trade_management_exit_plan_ck
        CHECK (exit_plan IN ('STANDARD', 'FIXED', 'FIXED_BREAK_EVEN', 'MULTI_DAY'));

COMMENT ON COLUMN trade_management.exit_plan IS
  'Exit rules of the trade: STANDARD, FIXED or FIXED_BREAK_EVEN for an adopted strategy (ADR-0031), '
  'MULTI_DAY for a multi-day breakout, whose stop and target stay as placed, also over a weekend '
  '(ADR-0130).';
