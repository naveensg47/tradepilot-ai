-- ADR-0110 (Naveen, 2026-12-21): drawdown brake. When the account's realised balance falls a set
-- share below its best level across days, the autopilot trades at half size ("Recovery mode")
-- until half of that fall is won back.

ALTER TABLE discipline_profile
    ADD COLUMN drawdown_brake_pct NUMERIC NOT NULL DEFAULT 5;

ALTER TABLE discipline_profile
    ADD CONSTRAINT discipline_drawdown_brake_ck CHECK (
        drawdown_brake_pct >= 0 AND drawdown_brake_pct <= 50);

COMMENT ON COLUMN discipline_profile.drawdown_brake_pct IS
  'Why: a losing run that keeps full size digs a hole faster than it can be climbed out of. Fall '
  'from the best realised balance (percent) at which Recovery mode halves the risk per trade until '
  'half of the fall is won back; 0 = off (ADR-0110).';

-- Recovery mode starting and ending are logged, so alerts and the trader's history show them.
ALTER TABLE discipline_event DROP CONSTRAINT discipline_event_type_ck;
ALTER TABLE discipline_event
    ADD CONSTRAINT discipline_event_type_ck CHECK (event_type IN (
        'STATE_CHANGED', 'KILL', 'RESUME_REQUESTED', 'RESUMED', 'SETTING_TIGHTENED',
        'SETTING_PENDING', 'SETTING_APPLIED', 'SETTING_CANCELLED', 'GOOD_DAY_PROTECTED',
        'RECOVERY_MODE_ON', 'RECOVERY_MODE_OFF'));
