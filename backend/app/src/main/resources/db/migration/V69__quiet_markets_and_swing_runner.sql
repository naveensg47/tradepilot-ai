-- Holiday guard (ADR-0119), weekend gap prep (ADR-0120) and scalp to swing (ADR-0121).

-- The trader's three switches, changed from Settings > Quiet markets.
CREATE TABLE quiet_market (
    id              SMALLINT    PRIMARY KEY DEFAULT 1,
    holiday_mode    TEXT        NOT NULL,
    weekend_prep    BOOLEAN     NOT NULL,
    scalp_to_swing  BOOLEAN     NOT NULL,
    changed_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT quiet_market_single_row_ck CHECK (id = 1),
    CONSTRAINT quiet_market_holiday_mode_ck
        CHECK (holiday_mode IN ('AUTO', 'HALF_SIZE', 'PAUSE', 'OFF'))
);

COMMENT ON TABLE quiet_market IS
  'Why: holidays and weekends are thin and jumpy, so by default the autopilot trades smaller or not '
  'at all on holidays and gets gold trades ready for the weekend gap. The trader can change this in '
  'Settings; the choice must survive a restart. One row; no row means the defaults (all on).';
COMMENT ON COLUMN quiet_market.holiday_mode IS
  'AUTO (pause on Christmas and New Year''s Day, half size on thin days), HALF_SIZE, PAUSE or OFF.';
COMMENT ON COLUMN quiet_market.weekend_prep IS
  'TRUE: before gold''s weekend close, losing or flat gold trades are closed and winners get a '
  'tighter stop (ADR-0120).';
COMMENT ON COLUMN quiet_market.scalp_to_swing IS
  'TRUE: the last part of a scalp past target 2 runs on as a swing when the 1h and 4h charts agree '
  '(ADR-0121).';

-- A scalp whose last part runs on as a swing: since when, and its new final target. The trade is
-- then managed on the 1 hour chart (timeframe and atr change with it).
ALTER TABLE trade_management
    ADD COLUMN runner_since  TIMESTAMPTZ,
    ADD COLUMN runner_target NUMERIC,
    ADD CONSTRAINT trade_management_runner_ck
        CHECK ((runner_since IS NULL) = (runner_target IS NULL));

COMMENT ON COLUMN trade_management.runner_since IS
  'When the last part of a scalp became a swing (ADR-0121); NULL when it did not.';
COMMENT ON COLUMN trade_management.runner_target IS
  'Final target of that swing, further out than the scalp''s target 3 (ADR-0121).';
