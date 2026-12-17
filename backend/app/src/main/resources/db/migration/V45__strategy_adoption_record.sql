-- Strategy adoption record (R14): a permanent, append-only line for every adoption and
-- retirement of a strategy the autopilot trades, saying who made it (the trader or the daily
-- strategy health check), from which search and research rules, and why. adopted_strategy keeps
-- what is in use now; this keeps how it got there.

CREATE TABLE strategy_adoption_record (
    id                   BIGSERIAL   PRIMARY KEY,
    user_id              UUID        NOT NULL REFERENCES app_user (id),
    action               TEXT        NOT NULL,
    actor                TEXT        NOT NULL,
    adopted_strategy_id  BIGINT      NOT NULL REFERENCES adopted_strategy (id),
    symbol               TEXT        NOT NULL,
    style                TEXT        NOT NULL,
    search_id            BIGINT,
    candidate_id         TEXT,
    playbook_id          TEXT,
    rules_version        TEXT,
    reason               TEXT        NOT NULL,
    recorded_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT strategy_adoption_record_action_ck CHECK (action IN ('ADOPTED', 'RETIRED')),
    CONSTRAINT strategy_adoption_record_actor_ck CHECK (actor IN ('TRADER', 'HEALTH_CHECK'))
);

CREATE INDEX strategy_adoption_record_user_idx
    ON strategy_adoption_record (user_id, recorded_at DESC);

-- Immutable: a record, once written, can be neither changed nor removed.
CREATE FUNCTION strategy_adoption_record_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'strategy_adoption_record is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER strategy_adoption_record_no_change
    BEFORE UPDATE OR DELETE ON strategy_adoption_record
    FOR EACH ROW EXECUTE FUNCTION strategy_adoption_record_immutable();

COMMENT ON TABLE strategy_adoption_record IS
  'Why: which strategy the autopilot trades can change by the trader''s hand or by the daily '
  'strategy health check (ADR-0067). This append-only record keeps every adoption and retirement '
  'with who made it, the search and research rules behind it, and why, so a change of strategy is '
  'always explainable afterwards (R14). Rows cannot be updated or deleted.';
COMMENT ON COLUMN strategy_adoption_record.actor IS
  'TRADER: adopted or stopped in the app. HEALTH_CHECK: the daily strategy health check.';
COMMENT ON COLUMN strategy_adoption_record.rules_version IS
  'Research rules the search ran under, for example research-v2 (R12); NULL when unknown.';
