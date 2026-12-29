# Learning note: a second look before entering (ADR-0134)

## Concepts
- **Stale decisions**: a plan is made with the facts of one moment and used at another. The longer the
  gap, the more a cheap check just before acting is worth.
- **Fail open or fail closed**: when a check cannot answer, does the action go on or stop? Safety limits
  fail closed (no trade). This check is about quality, so it fails open (trade as planned).
- **Counterfactual**: a skipped trade has no result, so skipping always looks harmless. Following what
  it would have done, by the same rule as the entered ones, makes the choice measurable.
- **Time budget**: the limit covers the whole look, not only the AI call. A slow candle download uses up
  the same ten seconds.

## Patterns
- **Port and adapter**: `SecondLookJudge` (port) and `ClaudeSecondLookJudge` (adapter);
  `EntrySecondLook` lets the firer ask without knowing who answers.
- **Future with a timeout**: `SecondLookService` runs the look on its own virtual thread and stops
  waiting at the limit, whatever the thread is doing.
- **Pure core**: `SecondLookScorer` takes candles and returns a result; `SecondLookFollower` does the
  loading and storing.
- **Cursor that waits**: `JdbcAlertFeed.readyFired` holds later alerts back while an earlier trade is
  still being checked, so none is skipped.

## Explore
1. `DecisionPipelineOwnReadTest.afterTheLookTheEntryUsesThePriceNow` shows the four ways an entry ends.
2. `SELECT verdict, reason, waited_ms, entry_price, price_after, outcome, points FROM second_look ORDER BY id DESC;`
3. Watch the log for `SECOND LOOK`.
