-- ADR-0198: scalp, intraday and swing paper trades in weekly Nifty and Sensex options.
CREATE TABLE index_paper_trade (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    market       TEXT          NOT NULL,
    type         TEXT          NOT NULL,
    side         TEXT          NOT NULL,
    reason       TEXT          NOT NULL,
    signal_at    TIMESTAMPTZ   NOT NULL,
    opened_at    TIMESTAMPTZ   NOT NULL,
    close_by     TIMESTAMPTZ   NOT NULL,
    units        INTEGER       NOT NULL,
    entry_index  NUMERIC(14,2) NOT NULL,
    stop_index   NUMERIC(14,2),
    target_index NUMERIC(14,2),
    legs         JSONB         NOT NULL,
    max_loss     NUMERIC(14,2) NOT NULL,
    checked_to   TIMESTAMPTZ   NOT NULL,
    closed_at    TIMESTAMPTZ,
    exit_index   NUMERIC(14,2),
    exit_reason  TEXT,
    gross        NUMERIC(14,2) NOT NULL,
    charges      NUMERIC(14,2) NOT NULL,
    CONSTRAINT index_paper_trade_signal_uq UNIQUE (market, type, signal_at),
    CONSTRAINT index_paper_trade_type_ck CHECK (type IN ('SCALP', 'INTRADAY', 'SWING')),
    CONSTRAINT index_paper_trade_side_ck CHECK (side IN ('BUY', 'SELL')),
    CONSTRAINT index_paper_trade_reason_ck
        CHECK (exit_reason IN ('TARGET', 'STOP', 'TIME', 'EXPIRY')),
    CONSTRAINT index_paper_trade_end_ck
        CHECK ((closed_at IS NULL) = (exit_reason IS NULL) AND (closed_at IS NULL) = (exit_index IS NULL))
);

CREATE INDEX index_paper_trade_opened_ix ON index_paper_trade (opened_at);

COMMENT ON TABLE index_paper_trade IS
  'Why: three option rules are judged by a record made while the market moves, not worked out later. '
  'Kept apart from the trade tables on purpose: nothing here is an order, and nothing that sizes, '
  'limits or judges the autopilot may read it.';
COMMENT ON COLUMN index_paper_trade.legs IS
  'The options: side, call or put, strike, expiry, entry and newest price in index points.';
COMMENT ON COLUMN index_paper_trade.gross IS
  'Rupees before charges, at the newest prices while open. Option prices are estimates.';
