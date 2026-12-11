-- Price action reading (ADR-0035): each decision keeps what the chart showed (structure, last candle,
-- nearest key levels, the setup if any, the bigger size's structure), so AI Insights can draw the
-- levels and explain in a trader's words why the autopilot traded or waited.
-- Nullable: rows from before this migration, runs that stopped earlier, or price action switched off.

ALTER TABLE analysis_run ADD COLUMN price_action JSONB;

COMMENT ON COLUMN analysis_run.price_action IS
  'PriceActionSnapshot as JSON: structure, last break, last candle shape, key levels above and '
  'below, the setup (direction, kind, stop, next level, reason) and the bigger size''s structure '
  '(ADR-0035); NULL when not read.';
