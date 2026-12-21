-- ADR-0116: trades are no longer closed because time went by. The trade manager's time stop is
-- off by default (tradepilot.trading.manager.time-stop-bars: 0), so a managed trade may have no
-- time limit at all. Trades open at upgrade lose theirs too, so none is closed by the old limit.

ALTER TABLE trade_management ALTER COLUMN time_stop_at DROP NOT NULL;

UPDATE trade_management
SET time_stop_at = NULL
WHERE trade_id IN (SELECT id FROM trade WHERE status = 'OPEN');

COMMENT ON COLUMN trade_management.time_stop_at IS
    'Closed at market then if target 1 has not been reached; NULL when time stops are off (ADR-0116).';
