-- Phase 2a decisions (ADR-0014, ADR-0016). One analysis_run row per instrument per candle close,
-- taken or skipped; one signal row per taken setup. Both are append-only audit records: the
-- application inserts them and never updates a decision (signal.status is the one moving part).

CREATE TABLE analysis_run (
    id               BIGSERIAL   PRIMARY KEY,
    symbol           TEXT        NOT NULL,
    timeframe        TEXT        NOT NULL,
    candle_open_time TIMESTAMPTZ NOT NULL,
    decided_at       TIMESTAMPTZ NOT NULL,
    close_price      NUMERIC     NOT NULL,
    regime           TEXT,
    regime_reason    TEXT,
    indicators       JSONB,
    market_context   JSONB,
    outcome          TEXT        NOT NULL,
    skip_reason      TEXT,
    skip_detail      TEXT,
    ai_judgement     JSONB,
    ai_model         TEXT,
    ai_input_tokens  INTEGER,
    ai_output_tokens INTEGER,
    ai_latency_ms    INTEGER,
    prompt_version   TEXT,
    CONSTRAINT analysis_run_candle_uq UNIQUE (symbol, timeframe, candle_open_time),
    CONSTRAINT analysis_run_outcome_ck CHECK (outcome IN ('SIGNAL', 'SKIPPED')),
    CONSTRAINT analysis_run_skip_ck CHECK ((outcome = 'SKIPPED') = (skip_reason IS NOT NULL)),
    CONSTRAINT analysis_run_regime_ck
        CHECK (regime IS NULL OR regime IN ('TRENDING_UP', 'TRENDING_DOWN', 'RANGING', 'CHAOTIC'))
);

CREATE INDEX analysis_run_recent_idx ON analysis_run (decided_at DESC);
CREATE INDEX analysis_run_symbol_recent_idx ON analysis_run (symbol, decided_at DESC);

COMMENT ON TABLE analysis_run IS
  'Why: every candle close of every instrument is analysed once and the outcome is kept here, '
  'taken or skipped, with the regime, indicators, funding and open interest, the AI verdict and '
  'the reason. AI Insights shows these rows, the daily debrief summarises them and backtests are '
  'compared with them. The unique key makes a repeated candle event harmless (no second AI call).';
COMMENT ON COLUMN analysis_run.regime IS 'Label from the code classifier (ADR-0015); NULL when the run stopped earlier.';
COMMENT ON COLUMN analysis_run.indicators IS 'IndicatorSnapshot as JSON: the exact numbers the AI was shown.';
COMMENT ON COLUMN analysis_run.market_context IS 'Funding rate and open interest as JSON; NULL when the exchange did not answer.';
COMMENT ON COLUMN analysis_run.skip_reason IS 'SkipReason enum, e.g. REGIME_CHAOTIC, NO_SETUP, LOW_REWARD_TO_RISK.';
COMMENT ON COLUMN analysis_run.ai_judgement IS 'Validated AI verdict as JSON (direction, setup type, conviction, reasoning); never prices or size.';
COMMENT ON COLUMN analysis_run.prompt_version IS 'Version of the AI prompt; part of the strategy version.';

CREATE TABLE signal (
    id               BIGSERIAL   PRIMARY KEY,
    analysis_run_id  BIGINT      NOT NULL REFERENCES analysis_run (id),
    symbol           TEXT        NOT NULL,
    timeframe        TEXT        NOT NULL,
    direction        TEXT        NOT NULL,
    setup_type       TEXT        NOT NULL,
    conviction       SMALLINT    NOT NULL,
    entry_price      NUMERIC     NOT NULL,
    stop_price       NUMERIC     NOT NULL,
    target1_price    NUMERIC     NOT NULL,
    target2_price    NUMERIC     NOT NULL,
    target3_price    NUMERIC     NOT NULL,
    risk_per_unit    NUMERIC     NOT NULL,
    reward_to_risk   NUMERIC     NOT NULL,
    opposing_level   NUMERIC,
    size_contracts   BIGINT      NOT NULL,
    risk_amount      NUMERIC     NOT NULL,
    notional         NUMERIC     NOT NULL,
    leverage         NUMERIC     NOT NULL,
    capped_by_leverage BOOLEAN   NOT NULL,
    reference_equity NUMERIC     NOT NULL,
    status           TEXT        NOT NULL DEFAULT 'NEW',
    created_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT signal_run_uq UNIQUE (analysis_run_id),
    CONSTRAINT signal_direction_ck CHECK (direction IN ('LONG', 'SHORT')),
    CONSTRAINT signal_conviction_ck CHECK (conviction BETWEEN 1 AND 5),
    CONSTRAINT signal_size_ck CHECK (size_contracts > 0),
    CONSTRAINT signal_stop_side_ck CHECK (
        (direction = 'LONG' AND stop_price < entry_price)
        OR (direction = 'SHORT' AND stop_price > entry_price))
);

CREATE INDEX signal_symbol_created_idx ON signal (symbol, created_at DESC);

COMMENT ON TABLE signal IS
  'Why: one row per taken setup holds the exact trade plan computed by code (entry, stop, '
  'targets at 1R/2R/3R, size for the reference equity), so the tracker, the autopilot (Phase 2c) '
  'and the journal all work from the same numbers and planned can be compared with actual.';
COMMENT ON COLUMN signal.stop_price IS 'Stop-loss; the check constraint keeps it on the losing side of the entry.';
COMMENT ON COLUMN signal.reward_to_risk IS 'Room to the opposing swing level divided by risk; >= 1.5 to be stored.';
COMMENT ON COLUMN signal.reference_equity IS 'Equity the size was computed for; per-account sizing arrives with the discipline layer (Phase 2b).';
COMMENT ON COLUMN signal.status IS 'NEW until the tracker or the autopilot moves it.';
