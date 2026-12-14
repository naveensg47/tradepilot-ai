-- Sleep mode (ADR-0052): while the trader is asleep or away, the autopilot keeps trading under
-- safer limits and only unusual alerts reach the phone. One row per account that set it up.

CREATE TABLE sleep_mode (
    user_id          UUID        PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    schedule_enabled BOOLEAN     NOT NULL,
    starts_at        TIME        NOT NULL,
    ends_at          TIME        NOT NULL,
    away_until       TIMESTAMPTZ,
    committed_until  TIMESTAMPTZ,
    changed_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT sleep_mode_times_differ_ck CHECK (starts_at <> ends_at)
);

COMMENT ON TABLE sleep_mode IS
  'Why: a trader who is asleep or away cannot react, so the autopilot uses safer limits then '
  '(half risk, one open trade, stricter minimum score, longer break after losses) and only unusual '
  'alerts are sent. The schedule and "away until" must survive a restart, and so must the end of a '
  'sleep that has started, because ending sleep mode early is a loosening that is not allowed.';
COMMENT ON COLUMN sleep_mode.starts_at IS 'Daily start, local time in tradepilot.sleep.zone (IST).';
COMMENT ON COLUMN sleep_mode.ends_at IS 'Daily end, local time; earlier than starts_at means overnight.';
COMMENT ON COLUMN sleep_mode.away_until IS 'One-off "I''m away until": sleep mode from now until then.';
COMMENT ON COLUMN sleep_mode.committed_until IS
  'End of the sleep in progress, fixed when it started; later changes can lengthen it, never shorten it.';
