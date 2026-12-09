-- Phase 2c part 2 (ADR-0026): the trade manager. Once a real trade's entry fills, the manager
-- runs it to its exit: partial exit at target 1 with the stop moved to break-even, then a trailing
-- stop, a time stop when target 1 never comes, an early exit when the AI turns the other way, and
-- a close by hand. Its state lives in its own table so the manager and reconciliation never
-- overwrite each other's columns.

CREATE TABLE trade_management (
    trade_id            BIGINT      PRIMARY KEY REFERENCES trade (id),
    timeframe           TEXT        NOT NULL,
    target1_price       NUMERIC     NOT NULL,
    atr                 NUMERIC     NOT NULL,
    stage               TEXT        NOT NULL,
    stop_now            NUMERIC     NOT NULL,
    open_contracts      BIGINT      NOT NULL,
    best_price          NUMERIC     NOT NULL,
    partial_contracts   BIGINT      NOT NULL DEFAULT 0,
    target1_hit_at      TIMESTAMPTZ,
    time_stop_at        TIMESTAMPTZ NOT NULL,
    pending_client_id   TEXT,
    pending_kind        TEXT,
    pending_since       TIMESTAMPTZ,
    exit_reason         TEXT,
    exit_attempts       INTEGER     NOT NULL DEFAULT 0,
    updated_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT trade_management_stage_ck
        CHECK (stage IN ('INITIAL', 'BREAK_EVEN', 'TRAILING', 'EXITING')),
    CONSTRAINT trade_management_pending_ck
        CHECK (pending_kind IS NULL OR pending_kind IN ('PARTIAL', 'EXIT')),
    CONSTRAINT trade_management_contracts_ck
        CHECK (open_contracts >= 0 AND partial_contracts >= 0)
);

COMMENT ON TABLE trade_management IS
  'Why: an open trade is managed after its entry fills (partial exit at target 1, stop to '
  'break-even, trailing stop, time stop, early exit, close by hand). This row holds where each open '
  'trade stands in that plan and the stop it has on the exchange now, so a restart picks up exactly '
  'where it left off and the Positions page can show the next step.';
COMMENT ON COLUMN trade_management.stage IS
  'INITIAL (waiting for target 1), BREAK_EVEN (target 1 reached, stop at entry), TRAILING (stop '
  'follows the price), EXITING (a market close was sent).';
COMMENT ON COLUMN trade_management.stop_now IS 'Stop-loss trigger price on the exchange now; only ever moves in the trade''s favour.';
COMMENT ON COLUMN trade_management.best_price IS 'Most favourable price seen since entry; the trailing stop hangs below (long) or above (short) it.';
COMMENT ON COLUMN trade_management.target1_hit_at IS 'When the price first reached target 1; from then on there is no time stop and the partial exit is not tried again.';
COMMENT ON COLUMN trade_management.atr IS 'Average true range (14) of the signal candle; sets the trailing distance.';
COMMENT ON COLUMN trade_management.pending_client_id IS 'Client order id of a partial or closing order whose answer was lost; looked up until known.';
COMMENT ON COLUMN trade_management.exit_reason IS 'Why the manager closed it (TIME_STOP, EARLY_EXIT, MANUAL); reconciliation records it on the trade.';
