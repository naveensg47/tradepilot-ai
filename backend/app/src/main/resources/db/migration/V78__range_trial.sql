-- Sideways trial (ADR-0146): its switch, and an exit plan that closes a trade after a day.

CREATE TABLE range_trial_switch (
    id            SMALLINT    PRIMARY KEY DEFAULT 1,
    enabled       BOOLEAN     NOT NULL,
    parked_itself BOOLEAN     NOT NULL DEFAULT FALSE,
    changed_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT range_trial_switch_single_row_ck CHECK (id = 1)
);

COMMENT ON TABLE range_trial_switch IS
  'Why: the sideways trial can be parked by the trader, or parks itself after losing too much, and '
  'that must survive a restart. One row; no row means the configured start value (on). Losses '
  'before changed_at no longer count toward parking.';

ALTER TABLE trade_management
    DROP CONSTRAINT trade_management_exit_plan_ck,
    ADD CONSTRAINT trade_management_exit_plan_ck
        CHECK (exit_plan IN ('STANDARD', 'FIXED', 'FIXED_BREAK_EVEN', 'MULTI_DAY', 'RANGE_TRIAL'));

COMMENT ON COLUMN trade_management.exit_plan IS
  'Exit rules of the trade: STANDARD, FIXED or FIXED_BREAK_EVEN for an adopted strategy (ADR-0031), '
  'MULTI_DAY for a multi-day breakout, whose stop and target stay as placed, also over a weekend '
  '(ADR-0130), RANGE_TRIAL for the sideways trial, which is closed after a day at the latest '
  '(ADR-0146).';
