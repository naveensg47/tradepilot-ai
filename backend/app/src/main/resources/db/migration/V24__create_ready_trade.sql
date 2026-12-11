-- Ready trades (ADR-0039): trades the AI expects may set up soon, armed by code and entered the
-- moment the live price reaches the trigger, without waiting for the next AI read.

CREATE TABLE ready_trade (
    id                 BIGSERIAL   PRIMARY KEY,
    symbol             TEXT        NOT NULL,
    source_decision_id BIGINT      NOT NULL REFERENCES analysis_run (id),
    direction          TEXT        NOT NULL,
    setup_type         TEXT        NOT NULL,
    conviction         INTEGER     NOT NULL,
    trigger_price      NUMERIC     NOT NULL,
    stop_price         NUMERIC     NOT NULL,
    target1_price      NUMERIC     NOT NULL,
    target2_price      NUMERIC     NOT NULL,
    target3_price      NUMERIC     NOT NULL,
    atr                NUMERIC     NOT NULL,
    price_at_arming    NUMERIC     NOT NULL,
    reason             TEXT        NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL,
    expires_at         TIMESTAMPTZ NOT NULL,
    status             TEXT        NOT NULL DEFAULT 'WAITING',
    closed_at          TIMESTAMPTZ,
    closed_detail      TEXT,
    fired_decision_id  BIGINT      REFERENCES analysis_run (id),
    CONSTRAINT ready_trade_direction_ck CHECK (direction IN ('LONG', 'SHORT')),
    CONSTRAINT ready_trade_status_ck CHECK (status IN (
        'WAITING', 'FIRED', 'EXPIRED', 'REPLACED', 'STOPPED_OUT_FIRST')),
    CONSTRAINT ready_trade_expiry_ck CHECK (expires_at > created_at)
);

CREATE INDEX ready_trade_waiting_ix ON ready_trade (symbol) WHERE status = 'WAITING';

COMMENT ON TABLE ready_trade IS
  'Why: fast scalps play out in 5 to 15 minutes, faster than the AI reads the market. Each read may '
  'leave up to two trades with a trigger price; code watches every live price and enters the '
  'moment a trigger trades. Kept so they survive a restart and so each one can be traced to the '
  'read that made it and the trade it became (ADR-0039).';
COMMENT ON COLUMN ready_trade.price_at_arming IS
  'Price when armed: a trigger above it fires when the price rises to it, one below when it falls.';
COMMENT ON COLUMN ready_trade.status IS
  'WAITING armed; FIRED entered; EXPIRED time ran out; REPLACED by a newer read; STOPPED_OUT_FIRST '
  'the price reached the stop before the trigger.';
