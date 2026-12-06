-- Every table carries a COMMENT that explains why it exists (convention from ADR-0010).
-- The comment lives in the database itself, so it shows up in psql (\dt+), IntelliJ's database
-- tool window and any schema browser, not only in Java code. SchemaDocumentationIT enforces it.
-- Migrations are append-only: V1 and V2 are already applied, so their comments are added here.

COMMENT ON TABLE candle IS
  'Why: closed OHLCV candles from the exchange. The analysis engine needs history (indicators, '
  'backtests) without re-downloading it, and the candle-close watcher needs the latest stored '
  'candle to know when a new one has closed. TimescaleDB hypertable, partitioned by open_time.';
COMMENT ON COLUMN candle.timeframe IS 'Resolution code, for example 15m or 1h (Timeframe enum).';
COMMENT ON COLUMN candle.open_time IS 'Epoch-aligned candle open time in UTC.';
COMMENT ON COLUMN candle.volume IS 'Traded volume in contracts.';

COMMENT ON TABLE shedlock IS
  'Why: distributed lock rows used by ShedLock so a scheduled job (for example the candle poll) '
  'runs on only one instance at a time, even when several backend instances are running.';
