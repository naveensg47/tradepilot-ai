-- Sizing by recent results (ADR-0138): each check records the share of the usual size the market's
-- own recent results left. The "no size increase after a loss" rule needs it: a loss taken at half
-- size in a weak market must not hold the next trade in a strong market to that size.
ALTER TABLE pre_trade_check ADD COLUMN results_share NUMERIC;

ALTER TABLE pre_trade_check ADD CONSTRAINT pre_trade_check_results_share_ck
    CHECK (results_share IS NULL OR (results_share > 0 AND results_share <= 1));

COMMENT ON COLUMN pre_trade_check.results_share IS
  'Share of the usual size left by the recent results of the market and trade type (ADR-0138): 1 = '
  'not cut, 0.5 = half. NULL for checks made before V75.';
