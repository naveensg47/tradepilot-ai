-- ADR-0067: a daily health check of every adopted strategy. It replays the adopted rules on the
-- newest real-market candles with full costs, compares the result with what the strategy search
-- promised, and records what it did about it (nothing, replaced by a better one, or retired).
CREATE TABLE strategy_health (
    id                   BIGSERIAL   PRIMARY KEY,
    user_id              UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    adopted_strategy_id  BIGINT      NOT NULL REFERENCES adopted_strategy (id) ON DELETE CASCADE,
    symbol               TEXT        NOT NULL,
    style                TEXT        NOT NULL,
    checked_at           TIMESTAMPTZ NOT NULL,
    status               TEXT        NOT NULL,
    action               TEXT        NOT NULL,
    report               JSONB       NOT NULL,
    replacement_id       BIGINT      REFERENCES adopted_strategy (id) ON DELETE SET NULL,
    search_id            BIGINT      REFERENCES strategy_search (id) ON DELETE SET NULL,
    CONSTRAINT strategy_health_status_ck CHECK (status IN ('HEALTHY', 'QUIET', 'WEAKENING', 'BROKEN')),
    CONSTRAINT strategy_health_action_ck CHECK (action IN ('NONE', 'REPLACED', 'RETIRED', 'SUGGESTED'))
);

CREATE INDEX strategy_health_user_time_idx ON strategy_health (user_id, checked_at DESC);
CREATE INDEX strategy_health_adopted_idx ON strategy_health (adopted_strategy_id, checked_at DESC);

COMMENT ON TABLE strategy_health IS
  'Why: a strategy that worked on past months can stop working as the market changes. Each row is '
  'one daily check of an adopted strategy on fresh candles, so the trader can see whether it still '
  'earns what its search promised, and what the app did when it stopped (replaced or retired).';
COMMENT ON COLUMN strategy_health.report IS
  'Results of the last 30 and 90 days after costs, what the search expected, and a plain-language reason.';
COMMENT ON COLUMN strategy_health.replacement_id IS
  'The adoption that replaced this strategy when the check found a better one; NULL otherwise.';
COMMENT ON COLUMN strategy_health.search_id IS
  'The focused search run to look for a replacement; NULL when none was needed.';
