-- Phase 3c (ADR-0029): strategy research. Long candle history from the real market's public API,
-- strategy searches over it, and the strategies a trader adopted from a search.
-- (V16 is taken by the trading-style work.)

CREATE TABLE research_candle (
    symbol     TEXT        NOT NULL,
    timeframe  TEXT        NOT NULL,
    open_time  TIMESTAMPTZ NOT NULL,
    open       NUMERIC     NOT NULL,
    high       NUMERIC     NOT NULL,
    low        NUMERIC     NOT NULL,
    close      NUMERIC     NOT NULL,
    volume     NUMERIC     NOT NULL,
    source     TEXT        NOT NULL,
    PRIMARY KEY (symbol, timeframe, open_time),
    CONSTRAINT research_candle_high_ge_low CHECK (high >= low)
);

SELECT create_hypertable('research_candle', by_range('open_time', INTERVAL '90 days'));

COMMENT ON TABLE research_candle IS
  'Why: finding strategies needs one to two years of candles, but the live candle table holds the '
  'testnet''s ~90 days. Research candles come from the real market''s public history, are kept apart '
  'so they never mix with the prices the autopilot trades on, and are only read by the strategy search.';
COMMENT ON COLUMN research_candle.source IS 'Where the candle came from, for example delta:api.india.delta.exchange.';

CREATE TABLE research_history (
    symbol          TEXT        NOT NULL,
    timeframe       TEXT        NOT NULL,
    requested_from  TIMESTAMPTZ NOT NULL,
    synced_at       TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (symbol, timeframe)
);

COMMENT ON TABLE research_history IS
  'Why: an instrument''s history starts when it was listed. Remembering how far back the backfill has '
  'already asked stops every search from re-requesting the empty years before the listing.';
COMMENT ON COLUMN research_history.requested_from IS 'Oldest open time already asked for; older candles do not exist when none are stored before it.';

CREATE TABLE strategy_search (
    id           BIGSERIAL   PRIMARY KEY,
    user_id      UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    status       TEXT        NOT NULL,
    request      JSONB       NOT NULL,
    progress     TEXT,
    result       JSONB,
    error        TEXT,
    started_at   TIMESTAMPTZ NOT NULL,
    finished_at  TIMESTAMPTZ,
    CONSTRAINT strategy_search_status_ck CHECK (status IN ('RUNNING', 'DONE', 'FAILED'))
);

CREATE INDEX strategy_search_user_started_idx ON strategy_search (user_id, started_at DESC);

COMMENT ON TABLE strategy_search IS
  'Why: a search tries hundreds of strategies over years of candles and takes minutes, so it runs in '
  'the background and its ranked, validated results are kept to compare and adopt from later.';
COMMENT ON COLUMN strategy_search.result IS 'History coverage, how many strategies were tried, and the best ones per instrument and style with training and unseen-months results.';

CREATE TABLE adopted_strategy (
    id            BIGSERIAL   PRIMARY KEY,
    user_id       UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    symbol        TEXT        NOT NULL,
    style         TEXT        NOT NULL,
    candidate_id  TEXT        NOT NULL,
    search_id     BIGINT      REFERENCES strategy_search (id) ON DELETE SET NULL,
    strategy      JSONB       NOT NULL,
    adopted_at    TIMESTAMPTZ NOT NULL,
    retired_at    TIMESTAMPTZ,
    CONSTRAINT adopted_strategy_style_ck CHECK (style IN ('SCALP', 'INTRADAY', 'SWING'))
);

CREATE UNIQUE INDEX adopted_strategy_active_uq
    ON adopted_strategy (user_id, symbol, style) WHERE retired_at IS NULL;

COMMENT ON TABLE adopted_strategy IS
  'Why: the trader decides which discovered strategy each instrument and style should use; keeping '
  'every adoption (with when it was replaced) shows later which rules were live when a trade was taken.';
COMMENT ON COLUMN adopted_strategy.strategy IS 'The adopted rules: setup family, parameters, candle size, stop, target, break-even and time stop, plus the search results that justified it.';
COMMENT ON COLUMN adopted_strategy.retired_at IS 'When another strategy replaced it or the trader stopped using it; NULL while in use.';
