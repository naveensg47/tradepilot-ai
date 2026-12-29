# Learning note: size by recent results (ADR-0138)

## Concepts
- **R, the unit of risk:** profit divided by the money risked. -1 is a full loss at any size, so trades
  at half size and full size can be averaged together.
- **Hysteresis:** two levels, one to switch on (-0.1R) and one to switch off (+0.1R). With a single
  level, results near it would flip the size after every trade.
- **Block bootstrap:** trades on one day share the same market, so they are not independent. Redrawing
  whole days, not single trades, gives an honest range.
- **Test the idea before building it:** the "focus market" idea sounded right and failed the check. An
  afternoon of data is cheaper than a feature that costs money.

## Patterns
- **Pure rule plus thin component:** `ResultsSizeRule` has no database; `ResultsSizer` feeds it.
- **Derived state:** whether a market is cut is replayed from its trades, so there is no flag to go stale.
- **Default method on a port:** `TradeLedger.recentResults` returns nothing by default, so other ledgers
  keep working.

## Explore
1. `ResultsSizeRuleTest`, then `PreTradeGateTest.cutsForResultsAndSafetyModesStopAtAQuarter`.
2. `SELECT decision_id, allowed_risk_pct, results_share FROM pre_trade_check ORDER BY id DESC LIMIT 20;`
3. Watch the log for `Size by results`.
