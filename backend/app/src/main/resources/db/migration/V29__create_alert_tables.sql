-- Telegram alerts (ADR-0050): the trader's per-type alert switches, and how far the alert poller
-- has read each audit table, so a restart neither resends nor skips alerts.

CREATE TABLE alert_preference (
    alert_type  TEXT        PRIMARY KEY,
    enabled     BOOLEAN     NOT NULL,
    changed_at  TIMESTAMPTZ NOT NULL
);

COMMENT ON TABLE alert_preference IS
  'Why: the trader chooses which alerts (trade opened, target reached, trade closed, ready trades, '
  'morning report, safety stops, Delta or price problems) reach the phone, and the choice must '
  'survive a restart. One row per type the trader changed; no row means the type''s default.';
COMMENT ON COLUMN alert_preference.alert_type IS 'Stable key, for example tradeOpened (AlertType).';

CREATE TABLE alert_cursor (
    source      TEXT        PRIMARY KEY,
    last_id     BIGINT      NOT NULL,
    last_at     TIMESTAMPTZ,
    updated_at  TIMESTAMPTZ NOT NULL
);

COMMENT ON TABLE alert_cursor IS
  'Why: alerts are read from the append-only audit tables (trade_event, discipline_event, '
  'ready_trade, daily_review) as a change feed. This keeps, per source, the last row already turned '
  'into an alert, so a restart continues where it stopped instead of resending or skipping.';
COMMENT ON COLUMN alert_cursor.last_at IS
  'For sources read in time order (ready trades by the time they fired); NULL for id-only sources.';
