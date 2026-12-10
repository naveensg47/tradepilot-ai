-- Phase 3 (ADR-0032): regime playbooks. A playbook is a set of adopted strategies for one
-- instrument and style, one per kind of market (trending, sideways); in choppy markets it never
-- trades. Its parts are adopted_strategy rows that share a playbook_id and carry their market kind.

ALTER TABLE adopted_strategy
    ADD COLUMN regime      TEXT,
    ADD COLUMN playbook_id TEXT,
    ADD CONSTRAINT adopted_strategy_regime_ck CHECK (regime IS NULL OR regime IN ('TRENDING', 'RANGING')),
    ADD CONSTRAINT adopted_strategy_playbook_ck CHECK ((regime IS NULL) = (playbook_id IS NULL));

-- One strategy in use per instrument and style, or one per market kind for a playbook.
DROP INDEX adopted_strategy_active_uq;
CREATE UNIQUE INDEX adopted_strategy_active_uq
    ON adopted_strategy (user_id, symbol, style, COALESCE(regime, 'ALL')) WHERE retired_at IS NULL;

COMMENT ON COLUMN adopted_strategy.regime IS
  'For a regime playbook part, the only market kind it trades in (TRENDING or RANGING); NULL for a strategy that trades in every calm market.';
COMMENT ON COLUMN adopted_strategy.playbook_id IS
  'The playbook (search result id) this row is a part of; its parts are adopted and retired together. NULL outside a playbook.';
