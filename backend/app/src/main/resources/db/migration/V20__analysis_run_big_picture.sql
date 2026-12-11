-- Entry filters (ADR-0033): each decision keeps the bigger trend (1 hour and 4 hour) it was made
-- in, so AI Insights can show the "Big picture" badge and a skipped scalp can be explained later.
-- Nullable: rows from before this migration, and runs that stopped earlier, have no reading.

ALTER TABLE analysis_run ADD COLUMN big_picture JSONB;

COMMENT ON COLUMN analysis_run.big_picture IS
  'BigPicture as JSON: overall UP, DOWN or MIXED plus each bigger candle size''s trend, close and '
  'moving averages (ADR-0033); NULL when not read.';
