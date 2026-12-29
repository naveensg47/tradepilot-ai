# Making a budget last the day (ADR-0128)

## What changed
The AI's regular reads used to run at full speed until the money was gone, then stop. Now they slow
down early enough to keep going until the budget starts again at 00:00 UTC (05:30 IST).

## How it works
```
money left for reads = cap x 0.9 - spent today
cost of the rest     = reads still ahead today x expected cost of one read
                       (tried at each pace: FULL, QUIET_HALF, HALF, SLOWEST)
take the first pace whose cost fits the money left
```
It is worked out again before every read, so it corrects itself: a busy hour slows the next ones, a
quiet hour speeds them up again.

Where an adopted strategy is in use on the testnet, the reads are four times rarer (ADR-0144).

## Concepts
- **Feedback instead of a fixed plan:** nobody has to guess how busy the day will be. Each step
  compares what is left with what is still needed.
- **Graceful degradation:** when a resource runs short, give a bit less everywhere rather than
  everything first and nothing later. The least valuable part (quiet hours) gives way first.
- **A steady estimate:** early in the day an average of one or two calls is misleading, because the
  first call also writes the prompt cache. The configured estimate counts as ten calls, so real
  prices take over gradually (`DailyAiBudget.steadyReadCost`).
- **Check old assumptions with data:** ADR-0059 did not cache the stronger model because its calls
  were thought to be rare. The stored calls showed clusters, which is when a cache pays.

## How to explore
- `ReadPace` has no I/O; `ReadPaceTest` plays whole days through it.
- `AiLedRead.notNow` shows where the pace meets big candles and the opening bell.
- In the log look for `AI's own reads now at pace` and `AI call cost`.
- Change `TRADEPILOT_AI_DOLLARS_PER_DAY` in `.env` and restart to see a different pace.
