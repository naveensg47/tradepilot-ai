# Learning note: the strategy behind every trade (ADR-0129)

## The problem in one line
The app knew why it took a trade, but said it in code words, in a place nobody looks.

## Concepts
- **Setup, strategy, origin.** A setup is what the chart shows (a break and retest). An adopted
  strategy is a tested rule set from the Strategies page. The origin says who had the idea. A trade
  label needs the first and the last to be honest.
- **Derived data.** If a value can be worked out from what is stored, work it out. A copy can disagree
  with the original, and old rows would not have it.

## Patterns used
- **Read model**: `StrategyBasisReader` answers one question for a list of ids in one query, like
  `SignalTypes`. This avoids the "N+1" problem, one query per row.
- **Exhaustive `switch` on an enum**: `StrategyName.of` has no `default`, so adding a setup type
  without a name is a compile error, not a blank on the screen.
- **One source of words**: the API sends the sentence; the screens only place it.

## How to explore
1. Trades page: the Strategy column, and the "Strategy" line on a running trade.
2. API: `GET /api/v1/autopilot/trades`, field `strategy`.
3. SQL: `SELECT setup_type, count(*) FROM signal GROUP BY 1 ORDER BY 2 DESC;`
4. Tests: `StrategyBasisTest` checks that every name is free of trading jargon.
