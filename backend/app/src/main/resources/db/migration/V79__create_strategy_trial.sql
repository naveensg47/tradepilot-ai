-- ADR-0148: a newly adopted strategy practises for a few days before it places orders. Strategies
-- adopted before this migration have no row, so they keep trading as they are.
CREATE TABLE strategy_trial (
    adopted_strategy_id  BIGINT           PRIMARY KEY REFERENCES adopted_strategy (id) ON DELETE CASCADE,
    started_at           TIMESTAMPTZ      NOT NULL,
    ends_at              TIMESTAMPTZ      NOT NULL,
    open_trades          INTEGER          NOT NULL DEFAULT 0,
    closed_trades        INTEGER          NOT NULL DEFAULT 0,
    wins                 INTEGER          NOT NULL DEFAULT 0,
    total_r              DOUBLE PRECISION NOT NULL DEFAULT 0,
    checked_at           TIMESTAMPTZ,
    ended_at             TIMESTAMPTZ,
    outcome              TEXT,
    CONSTRAINT strategy_trial_ends_ck CHECK (ends_at > started_at),
    CONSTRAINT strategy_trial_outcome_ck CHECK (outcome IN ('PASSED', 'STARTED_BY_TRADER')),
    CONSTRAINT strategy_trial_ended_ck CHECK ((ended_at IS NULL) = (outcome IS NULL))
);

COMMENT ON TABLE strategy_trial IS
  'Why: a strategy that is new to the autopilot first practises without orders, and a restart must '
  'not cut that short or start it early. One row per adoption that had a trial; while ended_at is '
  'NULL its signals are stored but not traded. No row means it trades without a trial.';
COMMENT ON COLUMN strategy_trial.total_r IS
  'Result of the finished practice trades after costs, in R (the amount risked on one trade).';
COMMENT ON COLUMN strategy_trial.outcome IS
  'PASSED: the days were over and practice did not lose too much. STARTED_BY_TRADER: started early in the app.';
