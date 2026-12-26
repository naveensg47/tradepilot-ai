# Learning note: learn from every closed trade (ADR-0135)

## Concepts
- **Outcome bias**: judging a decision by its result. A good plan can lose. The review asks about the plan
  and has a cause for "a fair try that lost".
- **Small samples**: three heads in a row do not make a coin unfair. One lesson is a reminder; only a count
  over many trades is evidence, and it is always shown as "x of y".
- **Best and worst while open** (traders say MFE and MAE): how far the price went for and against a trade.
  A loser that was nearly at its target is a different problem from one that never moved.
- **Feedback into a prompt**: the model itself does not change. "Learning" here means the next read is
  given what the last trades taught, so it can be seen, checked and switched off.

## Patterns
- **Polling a table instead of an event**: `TradeReviewService` asks "which closed trade has no review?".
  It survives restarts and needs no change in the trading code.
- **Port and adapter**: `TradeReviewWriter` (port), `ClaudeTradeReviewWriter` (adapter).
- **Pure core**: `PricePath` and `TradePatterns` take values and return values, so tests need no mocks.
- **Upsert with a guard**: `ON CONFLICT ... WHERE NOT by_ai` lets a later try fill in a missing review but
  never overwrites a written one.

## Explore
1. `TradeReviewTest.namesOnlyWhatHappenedAtLeastThreeTimes` shows when a pattern is named.
2. `SELECT trade_id, cause, lesson, best_points, worst_points, after_target1 FROM trade_review ORDER BY id DESC;`
   Column `facts` holds exactly what the AI was given.
3. Watch the log for `TRADE REVIEW`.
