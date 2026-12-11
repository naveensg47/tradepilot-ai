-- Smarter exits (ADR-0041): after target 1 (part banked, stop to break-even) the manager now also
-- knows target 2. When the price reaches it, a second part of what is left is banked, the stop is
-- locked at target 1 or better, and the rest trails closer toward target 3, the take-profit that
-- waits on the exchange. Existing rows keep the old plan (no target 2).

ALTER TABLE trade_management
    ADD COLUMN target2_price  NUMERIC,
    ADD COLUMN target2_hit_at TIMESTAMPTZ;

ALTER TABLE trade_management DROP CONSTRAINT trade_management_stage_ck;
ALTER TABLE trade_management
    ADD CONSTRAINT trade_management_stage_ck
        CHECK (stage IN ('INITIAL', 'BREAK_EVEN', 'TRAILING', 'SECURED', 'EXITING'));

ALTER TABLE trade_management DROP CONSTRAINT trade_management_pending_ck;
ALTER TABLE trade_management
    ADD CONSTRAINT trade_management_pending_ck
        CHECK (pending_kind IS NULL OR pending_kind IN ('PARTIAL', 'PARTIAL2', 'EXIT'));

COMMENT ON COLUMN trade_management.target2_price IS
  'Why: the second target, moved to the exchange price like target 1. At it a second part is banked '
  'and the stop locked in profit. NULL when the signal had none or for an adopted strategy.';
COMMENT ON COLUMN trade_management.target2_hit_at IS
  'When the price first reached target 2; from then on the second partial is not tried again and '
  'the stop trails closer.';
COMMENT ON COLUMN trade_management.stage IS
  'INITIAL (waiting for target 1), BREAK_EVEN (target 1 reached, stop at entry), TRAILING (stop '
  'follows the price), SECURED (target 2 reached, stop locked at target 1 or better, closer trail), '
  'EXITING (a market close was sent).';
COMMENT ON COLUMN trade_management.partial_contracts IS
  'Contracts taken off so far at targets 1 and 2 (0 when none).';
