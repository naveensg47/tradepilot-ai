-- ADR-0068 (Naveen, 2026-12-16): protect a good day. Once today's realised profit reaches a share
-- of the balance, the rest of the day trades at half size, or stops if the trader chooses.

ALTER TABLE discipline_profile
    ADD COLUMN good_day_pct  NUMERIC NOT NULL DEFAULT 2,
    ADD COLUMN good_day_stop INTEGER NOT NULL DEFAULT 0;

ALTER TABLE discipline_profile
    ADD CONSTRAINT discipline_good_day_ck CHECK (
        good_day_pct >= 0 AND good_day_pct <= 50 AND good_day_stop IN (0, 1));

COMMENT ON COLUMN discipline_profile.good_day_pct IS
  'Why: a green day often turns red when size stays the same after a big win. Today''s gain in '
  'percent of the balance at the reset at which the day is protected; 0 = off (ADR-0068).';
COMMENT ON COLUMN discipline_profile.good_day_stop IS
  'What protecting a good day does: 0 = the rest of the day risks half as much per trade, '
  '1 = no new trades until midnight (ADR-0068).';

-- The half-size switch is logged once a day so it holds until midnight.
ALTER TABLE discipline_event DROP CONSTRAINT discipline_event_type_ck;
ALTER TABLE discipline_event
    ADD CONSTRAINT discipline_event_type_ck CHECK (event_type IN (
        'STATE_CHANGED', 'KILL', 'RESUME_REQUESTED', 'RESUMED', 'SETTING_TIGHTENED',
        'SETTING_PENDING', 'SETTING_APPLIED', 'SETTING_CANCELLED', 'GOOD_DAY_PROTECTED'));
