-- Candle history (TDD section 6). Prices are NUMERIC, never floating point; times are UTC.
CREATE EXTENSION IF NOT EXISTS timescaledb;

CREATE TABLE candle (
    symbol     TEXT        NOT NULL,
    timeframe  TEXT        NOT NULL,
    open_time  TIMESTAMPTZ NOT NULL,
    open       NUMERIC     NOT NULL,
    high       NUMERIC     NOT NULL,
    low        NUMERIC     NOT NULL,
    close      NUMERIC     NOT NULL,
    volume     NUMERIC     NOT NULL,
    PRIMARY KEY (symbol, timeframe, open_time),
    CONSTRAINT candle_high_ge_low CHECK (high >= low)
);

-- Hypertable partitioned by time; 30-day chunks suit 15m-1h candles for a handful of symbols.
SELECT create_hypertable('candle', by_range('open_time', INTERVAL '30 days'));
