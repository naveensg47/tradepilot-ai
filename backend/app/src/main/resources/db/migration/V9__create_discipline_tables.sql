-- Phase 2b discipline layer (ADR-0014, ADR-0022). Limits per account, looser values waiting for
-- the daily reset, and an append-only log of every trip, kill, resume and settings change.

CREATE TABLE discipline_profile (
    user_id                 UUID        PRIMARY KEY REFERENCES app_user (id),
    daily_loss_pct          NUMERIC     NOT NULL,
    max_trades_per_day      INTEGER     NOT NULL,
    max_open_positions      INTEGER     NOT NULL,
    loss_streak             INTEGER     NOT NULL,
    cooldown_minutes        INTEGER     NOT NULL,
    risk_pct                NUMERIC     NOT NULL,
    max_leverage            NUMERIC     NOT NULL,
    blackout_before_minutes INTEGER     NOT NULL,
    blackout_after_minutes  INTEGER     NOT NULL,
    min_checklist_score     INTEGER     NOT NULL,
    killed_at               TIMESTAMPTZ,
    resume_at               TIMESTAMPTZ,
    last_state              TEXT        NOT NULL DEFAULT 'ACTIVE',
    created_at              TIMESTAMPTZ NOT NULL,
    updated_at              TIMESTAMPTZ NOT NULL,
    -- Hard caps from ADR-0014 hold in the database too, whatever the code does.
    CONSTRAINT discipline_risk_cap_ck CHECK (risk_pct > 0 AND risk_pct <= 1),
    CONSTRAINT discipline_leverage_cap_ck CHECK (max_leverage >= 1 AND max_leverage <= 5),
    CONSTRAINT discipline_loss_pct_ck CHECK (daily_loss_pct > 0 AND daily_loss_pct <= 10),
    CONSTRAINT discipline_score_ck CHECK (min_checklist_score BETWEEN 0 AND 100),
    CONSTRAINT discipline_counts_ck CHECK (
        max_trades_per_day >= 1 AND max_open_positions >= 1 AND loss_streak >= 1
        AND cooldown_minutes >= 0 AND blackout_before_minutes >= 0 AND blackout_after_minutes >= 0),
    CONSTRAINT discipline_state_ck CHECK (last_state IN (
        'ACTIVE', 'COOLDOWN', 'BLACKOUT', 'PAUSED', 'LOCKED_FOR_DAY', 'KILLED')),
    CONSTRAINT discipline_resume_ck CHECK (resume_at IS NULL OR killed_at IS NOT NULL)
);

COMMENT ON TABLE discipline_profile IS
  'Why: the limits that protect an account from a bad day (daily loss, trades per day, open '
  'trades, cooldown after losses, risk per trade, leverage, news pause, minimum signal score) must '
  'survive restarts and be the same for every check, and the kill switch must hold until a resume '
  'takes effect at the daily reset. One row per user.';
COMMENT ON COLUMN discipline_profile.killed_at IS 'When the kill switch was pressed; NULL when not killed.';
COMMENT ON COLUMN discipline_profile.resume_at IS 'Daily reset at which trading resumes after a kill; NULL until the user asks to resume.';
COMMENT ON COLUMN discipline_profile.last_state IS 'State last written to discipline_event, so each change is logged exactly once.';

CREATE TABLE pending_setting_change (
    id           BIGSERIAL   PRIMARY KEY,
    user_id      UUID        NOT NULL REFERENCES app_user (id),
    setting      TEXT        NOT NULL,
    old_value    NUMERIC     NOT NULL,
    new_value    NUMERIC     NOT NULL,
    requested_at TIMESTAMPTZ NOT NULL,
    applies_at   TIMESTAMPTZ NOT NULL,
    status       TEXT        NOT NULL DEFAULT 'PENDING',
    resolved_at  TIMESTAMPTZ,
    CONSTRAINT pending_status_ck CHECK (status IN ('PENDING', 'APPLIED', 'CANCELLED')),
    CONSTRAINT pending_resolved_ck CHECK ((status = 'PENDING') = (resolved_at IS NULL))
);

-- At most one waiting change per limit and account.
CREATE UNIQUE INDEX pending_setting_one_per_setting_uq
    ON pending_setting_change (user_id, setting) WHERE status = 'PENDING';

COMMENT ON TABLE pending_setting_change IS
  'Why: loosening a limit in the moment is how a bad day becomes a blown account, so a looser '
  'value waits here and applies only at the next 00:00 reset ("tighten now, loosen tomorrow"). '
  'Rows are kept after they apply or are cancelled, as an audit trail.';

CREATE TABLE discipline_event (
    id          BIGSERIAL   PRIMARY KEY,
    user_id     UUID        REFERENCES app_user (id),
    event_type  TEXT        NOT NULL,
    reason      TEXT,
    detail      TEXT,
    occurred_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT discipline_event_type_ck CHECK (event_type IN (
        'STATE_CHANGED', 'KILL', 'RESUME_REQUESTED', 'RESUMED', 'SETTING_TIGHTENED',
        'SETTING_PENDING', 'SETTING_APPLIED', 'SETTING_CANCELLED'))
);

CREATE INDEX discipline_event_user_idx ON discipline_event (user_id, occurred_at DESC);

COMMENT ON TABLE discipline_event IS
  'Why: an append-only log of every lockout, cooldown, pause, blackout, kill, resume and settings '
  'change, so the user can see why trading stopped, the daily debrief can explain the day and the '
  'go-live gate can prove that no rule was ever broken. user_id NULL means platform-wide.';
COMMENT ON COLUMN discipline_event.reason IS 'Short code: the state entered, or the setting key.';
