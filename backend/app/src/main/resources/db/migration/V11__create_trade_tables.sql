-- Phase 2c autopilot execution (ADR-0024). Which account sends real orders, every bracket order
-- the autopilot sends with its life on the exchange, and an append-only audit log of each step.

-- Trading mode per account. PAPER keeps the Phase 2b behaviour (allowed checks become paper
-- trades); EXCHANGE sends bracket orders to Delta with the owner's key from .env.
CREATE TABLE trading_account (
    user_id    UUID        PRIMARY KEY REFERENCES app_user (id),
    mode       TEXT        NOT NULL DEFAULT 'PAPER',
    changed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT trading_account_mode_ck CHECK (mode IN ('PAPER', 'EXCHANGE'))
);

-- Phase 2 has one exchange key (the owner's), so at most one account may trade with it.
CREATE UNIQUE INDEX trading_account_one_exchange_uq ON trading_account (mode) WHERE mode = 'EXCHANGE';

COMMENT ON TABLE trading_account IS
  'Why: sending real orders is a deliberate choice per account, kept across restarts. Paper is the '
  'default; only one account can use the exchange key until per-user keys arrive in Phase 4.';

-- The mode in force when the check ran, so the paper ledger and the exchange ledger each count a
-- trade exactly once.
ALTER TABLE pre_trade_check ADD COLUMN trading_mode TEXT NOT NULL DEFAULT 'PAPER';
ALTER TABLE pre_trade_check ADD CONSTRAINT pre_trade_check_mode_ck
    CHECK (trading_mode IN ('PAPER', 'EXCHANGE'));
COMMENT ON COLUMN pre_trade_check.trading_mode IS 'PAPER: counted by the paper ledger. EXCHANGE: led to a row in trade.';

CREATE TABLE trade (
    id                 BIGSERIAL   PRIMARY KEY,
    pre_trade_check_id BIGINT      NOT NULL UNIQUE REFERENCES pre_trade_check (id),
    decision_id        BIGINT      NOT NULL REFERENCES analysis_run (id),
    user_id            UUID        NOT NULL REFERENCES app_user (id),
    symbol             TEXT        NOT NULL,
    direction          TEXT        NOT NULL,
    status             TEXT        NOT NULL,
    client_order_id    TEXT        NOT NULL UNIQUE,
    exchange_order_id  BIGINT,
    contracts          BIGINT      NOT NULL,
    filled_contracts   BIGINT      NOT NULL DEFAULT 0,
    contract_value     NUMERIC,
    planned_entry      NUMERIC     NOT NULL,
    stop_price         NUMERIC     NOT NULL,
    take_profit_price  NUMERIC     NOT NULL,
    entry_price        NUMERIC,
    exit_price         NUMERIC,
    fees               NUMERIC,
    pnl                NUMERIC,
    risk_pct           NUMERIC     NOT NULL,
    risk_amount        NUMERIC,
    equity_at_entry    NUMERIC,
    exit_reason        TEXT,
    note               TEXT,
    entry_expires_at   TIMESTAMPTZ NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL,
    opened_at          TIMESTAMPTZ,
    closed_at          TIMESTAMPTZ,
    updated_at         TIMESTAMPTZ NOT NULL,
    CONSTRAINT trade_direction_ck CHECK (direction IN ('LONG', 'SHORT')),
    CONSTRAINT trade_status_ck CHECK (status IN (
        'PLACING', 'UNCONFIRMED', 'REJECTED', 'WAITING_FOR_ENTRY', 'OPEN', 'CLOSED',
        'EXPIRED', 'CANCELLED')),
    CONSTRAINT trade_contracts_ck CHECK (contracts >= 0 AND filled_contracts >= 0),
    CONSTRAINT trade_risk_cap_ck CHECK (risk_pct > 0 AND risk_pct <= 1)
);

CREATE INDEX trade_user_idx ON trade (user_id, created_at DESC);
CREATE INDEX trade_live_idx ON trade (status) WHERE status IN ('PLACING', 'UNCONFIRMED', 'WAITING_FOR_ENTRY', 'OPEN');

COMMENT ON TABLE trade IS
  'Why: every bracket order the autopilot sends to the exchange (entry with its stop-loss and '
  'take-profit) needs one record of what was planned, what filled, how it ended and what it made or '
  'lost after fees. The discipline layer counts these as the account''s trades, reconciliation '
  'keeps them in line with the exchange, and the Autopilot and Positions pages show them.';
COMMENT ON COLUMN trade.client_order_id IS 'Idempotency key sent to the exchange; one per decision and account, so a retry can never double a trade.';
COMMENT ON COLUMN trade.status IS 'PLACING, UNCONFIRMED (sent, answer lost), REJECTED, WAITING_FOR_ENTRY, OPEN, CLOSED, EXPIRED (entry not filled in time), CANCELLED.';
COMMENT ON COLUMN trade.pnl IS 'Realised profit after fees in quote currency; set when CLOSED.';
COMMENT ON COLUMN trade.exit_reason IS 'STOP_LOSS, TAKE_PROFIT, KILL_SWITCH or OTHER (closed outside the app).';

CREATE TABLE trade_event (
    id         BIGSERIAL   PRIMARY KEY,
    trade_id   BIGINT      NOT NULL REFERENCES trade (id),
    event_type TEXT        NOT NULL,
    detail     TEXT        NOT NULL,
    at         TIMESTAMPTZ NOT NULL
);

CREATE INDEX trade_event_trade_idx ON trade_event (trade_id, at);

COMMENT ON TABLE trade_event IS
  'Why: an append-only audit log of every step of every real trade (sent, accepted, rejected, '
  'filled, expired, closed, mismatch found), so any trade can be explained afterwards and the '
  'go-live gate can prove what the autopilot did and when.';
