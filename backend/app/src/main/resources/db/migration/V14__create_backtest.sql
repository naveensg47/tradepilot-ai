-- Phase 3a (ADR-0027): backtests and strategy versions. A backtest replays stored candles through
-- the autopilot's own rules with a simulated broker that charges fees. Each distinct set of rules
-- is stored once as a strategy version, and every run points at the version it used, so results
-- of different rules are never mixed up.

CREATE TABLE strategy_version (
    id           BIGSERIAL   PRIMARY KEY,
    fingerprint  TEXT        NOT NULL,
    config       JSONB       NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    CONSTRAINT strategy_version_fingerprint_uq UNIQUE (fingerprint)
);

COMMENT ON TABLE strategy_version IS
  'Why: every backtest (and later every live trade) must say exactly which rules produced it - '
  'signal rules, trade-manager rules and discipline limits - so results of different rule sets are '
  'never compared as if they were one. One row per distinct set, found by its fingerprint.';
COMMENT ON COLUMN strategy_version.fingerprint IS 'First 16 hex digits of SHA-256 over every rule value in a fixed order; equal rules give equal fingerprints.';
COMMENT ON COLUMN strategy_version.config IS 'The rules themselves (StrategyConfig as JSON).';

CREATE TABLE backtest_run (
    id                   BIGSERIAL   PRIMARY KEY,
    user_id              UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    strategy_version_id  BIGINT      NOT NULL REFERENCES strategy_version (id),
    symbol               TEXT        NOT NULL,
    timeframe            TEXT        NOT NULL,
    source               TEXT        NOT NULL,
    range_from           TIMESTAMPTZ NOT NULL,
    range_to             TIMESTAMPTZ NOT NULL,
    starting_equity      NUMERIC     NOT NULL,
    overrides            JSONB,
    metrics              JSONB       NOT NULL,
    result               JSONB       NOT NULL,
    duration_ms          BIGINT      NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL,
    CONSTRAINT backtest_run_source_ck CHECK (source IN ('CODE_RULES', 'RECORDED_AI')),
    CONSTRAINT backtest_run_range_ck CHECK (range_from < range_to)
);

CREATE INDEX backtest_run_user_created_idx ON backtest_run (user_id, created_at DESC);

COMMENT ON TABLE backtest_run IS
  'Why: a backtest takes seconds and its answer is the evidence for changing a rule or going live, '
  'so each run is kept with the exact rules, range and starting balance it used, and can be '
  'reopened and compared later instead of being re-run.';
COMMENT ON COLUMN backtest_run.source IS 'CODE_RULES (every trending candle close is an idea) or RECORDED_AI (the AI''s past signals).';
COMMENT ON COLUMN backtest_run.overrides IS 'The "what if" changes asked for on top of the live settings, or NULL for the live settings.';
COMMENT ON COLUMN backtest_run.metrics IS 'Headline numbers after fees: trades, win rate, net profit, return, drawdown, profit factor, average R.';
COMMENT ON COLUMN backtest_run.result IS 'Every simulated trade, the balance curve, ideas seen and ideas skipped by reason.';
