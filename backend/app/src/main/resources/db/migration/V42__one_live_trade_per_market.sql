-- ADR-0075 (Sprint 01.1 review, 2026-12-16): one live trade per account and market. The pre-trade
-- check already refuses a second trade in a market, and entries now run one at a time per account;
-- this index is the backstop, so two entries for the same market can never both be recorded, even
-- if the in-process lock is bypassed. Closed, expired, cancelled and rejected trades do not count.
-- If this fails on an existing database, two live trades share a market: close one on Delta and
-- let reconciliation mark it before upgrading.

CREATE UNIQUE INDEX trade_one_live_per_market_uq
    ON trade (user_id, symbol)
    WHERE status IN ('PLACING', 'UNCONFIRMED', 'WAITING_FOR_ENTRY', 'OPEN');

COMMENT ON INDEX trade_one_live_per_market_uq IS
  'Why: Delta nets one position per market, so two live trades in one market would double the '
  'position under two brackets. At most one live trade per account and market (ADR-0075).';
