-- Re-entry after a wick stop-out (ADR-0060): when a quick wick takes a trade's stop and the price
-- closes straight back, code enters the same idea once more with a stop beyond the wick. The
-- re-entry is stored as a ready trade that fired at once, linked to the trade that was stopped,
-- and the unique key makes sure each stopped trade gets at most one re-entry.

ALTER TABLE ready_trade ADD COLUMN re_entry_of_trade BIGINT UNIQUE REFERENCES trade (id);

COMMENT ON COLUMN ready_trade.re_entry_of_trade IS
  'Set on a re-entry: the trade whose stop a wick took (ADR-0060). Unique, so one re-entry per '
  'stopped trade, and a re-entry that is stopped again is never re-entered.';
