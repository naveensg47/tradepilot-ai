-- Phase 2c (ADR-0025): each instrument's signals can use 15 minute, 1 hour or 4 hour candles.
-- One row per instrument once someone has chosen; no row means the configured default (1h).

CREATE TABLE signal_timeframe (
    symbol     TEXT        PRIMARY KEY,
    timeframe  TEXT        NOT NULL,
    changed_by UUID        REFERENCES app_user (id),
    changed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT signal_timeframe_ck CHECK (timeframe IN ('15m', '1h', '4h'))
);

COMMENT ON TABLE signal_timeframe IS
  'Why: the trader chooses the candle size each instrument is analysed on (15m for quick BTC '
  'moves, 4h for calmer swings). The decision pipeline reads it at every candle close, so a change '
  'applies from the next close of the new size; trades already open keep their own candle size.';
COMMENT ON COLUMN signal_timeframe.changed_by IS 'User who made the last change; NULL if set by an operator in SQL.';
