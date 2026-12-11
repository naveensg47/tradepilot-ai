-- Real-market analysis candles (ADR-0034): remembers where each instrument's stored candles of
-- each size were read from, so switching the source (testnet -> real market) reloads them once.

CREATE TABLE candle_feed (
    symbol     TEXT        NOT NULL,
    timeframe  TEXT        NOT NULL,
    source     TEXT        NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (symbol, timeframe)
);

COMMENT ON TABLE candle_feed IS
  'Why: the candle table is a copy of an exchange''s candles. Analysis must read the real market, '
  'not the thin testnet; this row says which source filled the stored candles of one instrument '
  'and size, so a change of source reloads the whole history once instead of mixing two markets.';
COMMENT ON COLUMN candle_feed.source IS 'Source name, for example delta:api.india.delta.exchange or exchange.';
