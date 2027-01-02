-- ADR-0201: strategy tools for every broker account: searches, strategies in use, league, and the
-- candles of Nifty, Sensex and India VIX that the free feed forgets after two months.
CREATE TABLE workshop_search (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account     TEXT        NOT NULL,
    status      TEXT        NOT NULL,
    progress    TEXT        NOT NULL,
    report      JSONB,
    started_at  TIMESTAMPTZ NOT NULL,
    finished_at TIMESTAMPTZ,
    CONSTRAINT workshop_search_status_ck CHECK (status IN ('RUNNING', 'DONE', 'FAILED')),
    CONSTRAINT workshop_search_end_ck CHECK ((status = 'RUNNING') = (finished_at IS NULL)),
    CONSTRAINT workshop_search_report_ck CHECK (status <> 'DONE' OR report IS NOT NULL)
);
CREATE INDEX workshop_search_account_ix ON workshop_search (account, id);
COMMENT ON TABLE workshop_search IS
  'Why: a search runs in the background and its finds are shown until the next one. Bitcoin and '
  'gold keep their own table, strategy_search.';

CREATE TABLE workshop_adoption (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account     TEXT        NOT NULL,
    market      TEXT        NOT NULL,
    type        TEXT        NOT NULL,
    strategy_id TEXT        NOT NULL,
    card        JSONB       NOT NULL,
    past_test   TEXT        NOT NULL,
    adopted_at  TIMESTAMPTZ NOT NULL,
    ended_at    TIMESTAMPTZ,
    CONSTRAINT workshop_adoption_type_ck CHECK (type IN ('SCALP', 'INTRADAY', 'SWING'))
);
CREATE UNIQUE INDEX workshop_adoption_in_use_uq
    ON workshop_adoption (account, market, type) WHERE ended_at IS NULL;
COMMENT ON TABLE workshop_adoption IS
  'Why: which strategy the trader picked for a market and trade type, and when, so a paper trade can '
  'be traced to its rules. The card is a copy, because searches are deleted.';

CREATE TABLE workshop_league_member (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account     TEXT        NOT NULL,
    market      TEXT        NOT NULL,
    type        TEXT        NOT NULL,
    strategy_id TEXT        NOT NULL,
    card        JSONB       NOT NULL,
    joined_at   TIMESTAMPTZ NOT NULL,
    left_at     TIMESTAMPTZ,
    CONSTRAINT workshop_league_member_uq UNIQUE (account, strategy_id),
    CONSTRAINT workshop_league_member_type_ck CHECK (type IN ('SCALP', 'INTRADAY', 'SWING'))
);
COMMENT ON TABLE workshop_league_member IS
  'Why: a strategy is frozen when it joins, so its later results are a fair test. Members that left '
  'stay, because forgetting losers would make the rest look better than they are.';

CREATE TABLE workshop_league_trade (
    member_id BIGINT           NOT NULL REFERENCES workshop_league_member (id),
    opened_at TIMESTAMPTZ      NOT NULL,
    closed_at TIMESTAMPTZ      NOT NULL,
    direction SMALLINT         NOT NULL,
    entry     DOUBLE PRECISION NOT NULL,
    exit      DOUBLE PRECISION NOT NULL,
    result    DOUBLE PRECISION NOT NULL,
    cost      DOUBLE PRECISION NOT NULL,
    ended     TEXT             NOT NULL,
    PRIMARY KEY (member_id, opened_at)
);
COMMENT ON TABLE workshop_league_trade IS
  'Why: the league''s record. Only ever added to, never worked out again, so a later change of '
  'prices or code cannot rewrite it.';
COMMENT ON COLUMN workshop_league_trade.result IS
  'After costs, as a multiple of the money at risk. An estimate for comparing strategies, not money.';

CREATE TABLE index_candle (
    symbol   TEXT             NOT NULL,
    interval TEXT             NOT NULL,
    start    TIMESTAMPTZ      NOT NULL,
    open     DOUBLE PRECISION NOT NULL,
    high     DOUBLE PRECISION NOT NULL,
    low      DOUBLE PRECISION NOT NULL,
    close    DOUBLE PRECISION NOT NULL,
    PRIMARY KEY (symbol, interval, start)
);
COMMENT ON TABLE index_candle IS
  'Why: the free feed keeps 5 minute candles for 60 days only. Keeping them lets every later search '
  'test scalps on a longer time.';

-- Which adopted strategy opened a paper trade; empty for the built-in rules of ADR-0198.
ALTER TABLE index_paper_trade ADD COLUMN strategy_id TEXT, ADD COLUMN strategy_name TEXT;
COMMENT ON COLUMN index_paper_trade.strategy_id IS
  'Adopted strategy that opened it, or empty for the built-in rule of its type.';
