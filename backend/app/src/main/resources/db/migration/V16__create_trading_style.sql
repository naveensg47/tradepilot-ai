-- ADR-0029: the trader picks a trading style per instrument (Scalp, Intraday or Swing). The style
-- sets the candle size, so it replaces the Phase 2c candle-size choice (signal_timeframe). Old
-- candle-size choices are not carried over: every instrument starts on the configured default
-- style (Scalp) until someone picks another.

CREATE TABLE trading_style (
    symbol     TEXT        PRIMARY KEY,
    style      TEXT        NOT NULL,
    changed_by UUID        REFERENCES app_user (id),
    changed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT trading_style_ck CHECK (style IN ('SCALP', 'INTRADAY', 'SWING'))
);

COMMENT ON TABLE trading_style IS
  'Why: the trader chooses how each instrument is traded (Scalp for quick point targets, Intraday, '
  'Swing). The style sets the candle size and the stop and target rules; the decision pipeline reads '
  'it at every candle close, so a change applies from the next close. Risk limits never depend on it.';
COMMENT ON COLUMN trading_style.changed_by IS 'User who made the last change; NULL if set by an operator in SQL.';

DROP TABLE signal_timeframe;
