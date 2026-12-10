-- Phase 3c follow-up (ADR-0031): the autopilot trades an adopted strategy the way it was tested.
-- A signal made by an adopted strategy records which one and its exit rules (break-even and time
-- limit), and the trade manager follows those rules for its trade instead of its own partial exit
-- and trailing stop.

ALTER TABLE signal
    ADD COLUMN adopted_strategy_id BIGINT REFERENCES adopted_strategy (id),
    ADD COLUMN strategy_candidate  TEXT,
    ADD COLUMN break_even_at_r     NUMERIC,
    ADD COLUMN time_stop_bars      INTEGER,
    ADD CONSTRAINT signal_strategy_exit_ck CHECK (
        (adopted_strategy_id IS NULL AND break_even_at_r IS NULL AND time_stop_bars IS NULL)
        OR (adopted_strategy_id IS NOT NULL AND break_even_at_r >= 0 AND time_stop_bars >= 1));

COMMENT ON COLUMN signal.adopted_strategy_id IS
  'The adopted strategy that made this signal; NULL when the trading style''s own rules made it.';
COMMENT ON COLUMN signal.strategy_candidate IS
  'The strategy''s id in its search (family, parameters, candle size, stop and target).';
COMMENT ON COLUMN signal.break_even_at_r IS
  'Profit in R at which the strategy moves the stop to the entry; 0 for never.';
COMMENT ON COLUMN signal.time_stop_bars IS
  'Candles after which the strategy closes an open trade.';

ALTER TABLE trade_management
    ADD COLUMN exit_plan TEXT NOT NULL DEFAULT 'STANDARD',
    ADD CONSTRAINT trade_management_exit_plan_ck
        CHECK (exit_plan IN ('STANDARD', 'FIXED', 'FIXED_BREAK_EVEN'));

COMMENT ON COLUMN trade_management.exit_plan IS
  'STANDARD (partial exit at target 1, break-even, trailing stop), FIXED (an adopted strategy: stop '
  'and target stay on the exchange, closed at its time limit) or FIXED_BREAK_EVEN (as FIXED, and the '
  'stop moves to the entry once target1_price is reached).';
