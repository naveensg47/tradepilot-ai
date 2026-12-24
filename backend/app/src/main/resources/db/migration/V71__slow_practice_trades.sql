-- Slow practice trades (ADR-0130): a multi-day breakout rule followed on new prices, no orders.

CREATE TABLE slow_trade (
    id           BIGINT      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    symbol       TEXT        NOT NULL,
    direction    TEXT        NOT NULL,
    opened_at    TIMESTAMPTZ NOT NULL,
    entry_price  NUMERIC     NOT NULL,
    stop_price   NUMERIC     NOT NULL,
    target_price NUMERIC     NOT NULL,
    day_range    NUMERIC     NOT NULL,
    status       TEXT        NOT NULL,
    closed_at    TIMESTAMPTZ,
    exit_price   NUMERIC,
    cost_points  NUMERIC,
    result_r     NUMERIC,
    CONSTRAINT slow_trade_once_uk UNIQUE (symbol, opened_at),
    CONSTRAINT slow_trade_direction_ck CHECK (direction IN ('LONG', 'SHORT')),
    CONSTRAINT slow_trade_status_ck CHECK (status IN ('OPEN', 'TARGET', 'STOPPED')),
    CONSTRAINT slow_trade_result_ck CHECK (
        (status = 'OPEN') = (closed_at IS NULL)
        AND (status = 'OPEN') = (exit_price IS NULL)
        AND (status = 'OPEN') = (cost_points IS NULL)
        AND (status = 'OPEN') = (result_r IS NULL))
);

-- The rule holds at most one trade per instrument.
CREATE UNIQUE INDEX slow_trade_one_open_uk ON slow_trade (symbol) WHERE status = 'OPEN';

COMMENT ON TABLE slow_trade IS
  'Why: the slower rule looked good on past prices, but not surely better than luck. Its trades on '
  'new prices are kept here, without orders, to find out before any money follows it (ADR-0130).';
COMMENT ON COLUMN slow_trade.day_range IS
  'Average day range in points when the trade opened; the stop is 3 of these away.';
COMMENT ON COLUMN slow_trade.cost_points IS
  'Fees, slippage and funding in points, taken off the result.';
COMMENT ON COLUMN slow_trade.result_r IS
  'Result after costs as a multiple of the amount risked: 0.5 is a target hit without costs.';

CREATE TABLE slow_trade_checkpoint (
    symbol    TEXT        PRIMARY KEY,
    open_time TIMESTAMPTZ NOT NULL,
    price     NUMERIC     NOT NULL
);

COMMENT ON TABLE slow_trade_checkpoint IS
  'Why: the computer sleeps and restarts, and a multi-day trade must not miss the hours in between. '
  'The next check continues after this 1 hour candle.';

CREATE TABLE slow_trade_switch (
    id         SMALLINT    PRIMARY KEY DEFAULT 1,
    enabled    BOOLEAN     NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT slow_trade_switch_single_row_ck CHECK (id = 1)
);

COMMENT ON TABLE slow_trade_switch IS
  'Why: the trader can switch slow practice trades off on the Trades page and the choice must '
  'survive a restart. One row; no row means the configured start value (on).';
