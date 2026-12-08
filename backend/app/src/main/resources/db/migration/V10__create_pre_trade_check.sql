-- Phase 2b pre-trade checks (ADR-0014, ADR-0022). Every signal is put through the discipline
-- layer for every account the moment it is made; the verdict (taken or vetoed, with every reason)
-- is stored here. In 2b nothing is sent to the exchange yet, so allowed checks are the account's
-- paper trades and feed the discipline counters; in 2c the same check gates the bracket order.

CREATE TABLE pre_trade_check (
    id               BIGSERIAL   PRIMARY KEY,
    decision_id      BIGINT      NOT NULL REFERENCES analysis_run (id),
    user_id          UUID        NOT NULL REFERENCES app_user (id),
    allowed          BOOLEAN     NOT NULL,
    state            TEXT        NOT NULL,
    vetoes           JSONB       NOT NULL,
    allowed_risk_pct NUMERIC     NOT NULL,
    checked_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT pre_trade_check_once_uq UNIQUE (decision_id, user_id),
    CONSTRAINT pre_trade_check_risk_ck CHECK (allowed_risk_pct > 0 AND allowed_risk_pct <= 1)
);

CREATE INDEX pre_trade_check_user_idx ON pre_trade_check (user_id, checked_at DESC);

COMMENT ON TABLE pre_trade_check IS
  'Why: discipline has the final say, so every signal is checked against each account''s limits '
  'before any order, and the verdict is kept with every reason (score too low, cooldown, news, '
  'stale data...). The Autopilot page shows these as "taken" or "blocked, because...", the '
  'discipline counters count allowed checks as trades, and the go-live gate proves no trade ever '
  'bypassed a rule.';
COMMENT ON COLUMN pre_trade_check.vetoes IS 'Every veto as JSON: code and plain-language message; [] when allowed.';
COMMENT ON COLUMN pre_trade_check.allowed_risk_pct IS 'Most risk the trade may take after the caps (hard cap 1%, no increase after a loss).';
