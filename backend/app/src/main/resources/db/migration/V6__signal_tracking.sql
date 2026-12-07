-- Phase 2a signal tracker (ADR-0019). The tracker follows every signal on live prices as a paper
-- trade: entry inside the entry window, then stop, targets or the time stop. Its progress lives on
-- the signal row (current state) and in signal_event (append-only history of every step).

ALTER TABLE signal
    ADD COLUMN best_target       SMALLINT    NOT NULL DEFAULT 0,
    ADD COLUMN activated_at      TIMESTAMPTZ,
    ADD COLUMN closed_at         TIMESTAMPTZ,
    ADD COLUMN exit_price        NUMERIC,
    ADD COLUMN result_r          NUMERIC,
    ADD COLUMN max_favourable_r  NUMERIC,
    ADD COLUMN max_adverse_r     NUMERIC,
    ADD CONSTRAINT signal_status_ck CHECK (
        status IN ('NEW', 'ACTIVE', 'EXPIRED', 'STOPPED', 'TARGET_HIT', 'TIMED_OUT')),
    ADD CONSTRAINT signal_best_target_ck CHECK (best_target BETWEEN 0 AND 3),
    ADD CONSTRAINT signal_closed_ck CHECK (
        (status IN ('NEW', 'ACTIVE')) = (closed_at IS NULL));

-- The tracker loads only open signals at startup.
CREATE INDEX signal_open_idx ON signal (status) WHERE status IN ('NEW', 'ACTIVE');

COMMENT ON COLUMN signal.status IS
  'NEW (waiting for entry), ACTIVE (entered), or closed: EXPIRED (never entered), STOPPED, '
  'TARGET_HIT (target 3), TIMED_OUT. Moved by the tracker; the autopilot takes over in 2c.';
COMMENT ON COLUMN signal.best_target IS 'Highest target reached while active (0 = none yet).';
COMMENT ON COLUMN signal.activated_at IS 'When the live price first reached the entry.';
COMMENT ON COLUMN signal.closed_at IS 'When the paper trade ended; NULL while NEW or ACTIVE.';
COMMENT ON COLUMN signal.exit_price IS 'Price the paper trade ended at (stop, target 3 or the last price at the time stop).';
COMMENT ON COLUMN signal.result_r IS 'Result in R (multiples of the risk per unit): -1 at the stop, +3 at target 3; 0 when expired.';
COMMENT ON COLUMN signal.max_favourable_r IS 'Furthest the price went in the trade''s favour while active, in R.';
COMMENT ON COLUMN signal.max_adverse_r IS 'Furthest the price went against the trade while active, in R (negative).';

CREATE TABLE signal_event (
    id          BIGSERIAL   PRIMARY KEY,
    signal_id   BIGINT      NOT NULL REFERENCES signal (id),
    event_type  TEXT        NOT NULL,
    price       NUMERIC     NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    source      TEXT        NOT NULL,
    CONSTRAINT signal_event_type_ck CHECK (event_type IN (
        'ACTIVATED', 'TARGET1', 'TARGET2', 'TARGET3', 'STOPPED', 'EXPIRED', 'TIMED_OUT')),
    CONSTRAINT signal_event_source_ck CHECK (source IN ('LIVE', 'CANDLE_REPLAY'))
);

CREATE INDEX signal_event_signal_idx ON signal_event (signal_id, occurred_at);

COMMENT ON TABLE signal_event IS
  'Why: an append-only history of each signal''s paper trade (entered, targets reached, stopped, '
  'expired, timed out) with the price and time, so AI Insights can show how a signal played out '
  'and the debrief and backtests can measure signal quality without any orders being placed.';
COMMENT ON COLUMN signal_event.source IS
  'LIVE from streamed prices; CANDLE_REPLAY when rebuilt from stored candles after downtime.';
