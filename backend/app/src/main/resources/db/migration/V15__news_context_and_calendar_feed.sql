-- Phase 3b news, sentiment and automatic calendar (ADR-0028).
-- 1. economic_event gets the feed's own id, so a later sync updates the same row instead of adding
--    a duplicate, and the time of the last sync, so restarts do not spend the feed's small free
--    call allowance.
-- 2. analysis_run keeps the headlines and Fear and Greed value the AI was shown, so a decision can
--    be explained later and replayed in what-if reports without calling the feeds again.

ALTER TABLE economic_event ADD COLUMN external_id TEXT;
ALTER TABLE economic_event ADD COLUMN synced_at TIMESTAMPTZ;

-- NULLs are distinct, so manual events (no external id) never conflict.
CREATE UNIQUE INDEX economic_event_source_external_uq ON economic_event (source, external_id);

COMMENT ON COLUMN economic_event.external_id IS 'Id of the event at the calendar feed; NULL for MANUAL events.';
COMMENT ON COLUMN economic_event.synced_at IS 'When the feed last wrote this row; the newest value spaces out feed calls.';

ALTER TABLE analysis_run ADD COLUMN news JSONB;

COMMENT ON COLUMN analysis_run.news IS
  'Headlines and Fear and Greed value given to the AI for this decision (ADR-0028); NULL when none.';
