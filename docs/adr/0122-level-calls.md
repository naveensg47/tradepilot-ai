# ADR-0122: The AI judges support, resistance and fake breakouts before it trades

**Status:** Accepted (2026-12-22; Naveen: "whenever the market goes to those points, it will hit SLs
and come back if there is no volume to back up the move ... 60-70% trades are taken when the market is
already moving one side ... you should be able to tell when the price reaches this point it will come
back or go these many points because of xxx reasons.")

## Context
The AI already got key levels, sweep and retest setups (ADR-0035) and a trade map (ADR-0061). Why did
it still mostly join moves?

1. A level was only a name and a price. Nothing said how often it had held, whether price had just
   poked through it, on what volume, or how far the next level was.
2. Nobody asked the question. The answer had fields for a trade, none for "what happens at 3640".
3. The prompt told it to put breakout triggers "just beyond the level" and code enters on the first
   tick, which is exactly where a fake breakout fills you.

Of trades 45 to 66, 16 of 22 were entered in the direction price had already moved in the hour before.

### What the candles say
Measured on Delta India candles, April to December 2026, both markets, about 19,500 tests of hourly
swing levels and yesterday's high and low (each level, trend and average known before the candle).

| Question | Result |
| --- | --- |
| Does a level hold or break? | Close to a coin flip: 48% to 50% turned back in each quarter of the data |
| Does the bigger trend matter? | A little: with the 1h and 4h trend 53% to 54% broke, against both 49% to 52% |
| After a 15m close beyond a level, does price come back to it within 4 hours? | 88% to 90% on less volume than normal, 76% to 78% on 2x volume or more |
| Does a high-volume break pay better? | No clear difference, before or after costs |
| Does waiting for the candle close, or for the retest, pay better than the first touch? | No clear difference per trade |
| How far is a level that holds overshot? | Median 0.34 to 0.36 of the hourly range (about 120 BTC points, 3 gold points); a quarter of the time 0.6 |

So Naveen's observation holds: most breaks come back, more so on weak volume, and levels that hold are
overshot far enough to take a tight stop. But **no simple level or volume rule makes money after costs.**
A first version of the study showed a large edge; it came from reading the hour still in progress, and
vanished once that was fixed.

## Decision
1. **Facts.** `LevelReader` (analysis.levels, pure) finds the two nearest levels each side from 15m
   candles: tests and holds in 10 days, state now (ahead, testing, poked back, just broken) with the
   volume of that candle, room to the next level both ways, and whether a break goes with the 1h and
   4h trend. `LevelHabits` counts the table above for this market over the last 60 days, again every
   6 hours, so the numbers follow the market.
2. **The question.** Prompt `setup-judge-v16` asks for a call on the nearest resistance and support on
   every answer: TURN_BACK, BREAK or FAKE_BREAK, the price it reaches next, and why. Trades are then
   planned from those calls, preferably at the level instead of in the middle of a move.
3. **The record.** `LevelCallScorer` checks each call on 5m candles: right when price, after reaching
   the level, gets to the target before it goes the same distance the other way. Guessing scores about
   half. The last 7 days go into the next read, by kind of call.
4. **On screen.** `GET /api/v1/insights/level-calls` and a card on the instrument page.

No new rule refuses a trade. `tradepilot.signal.level-outlook.enabled=false` removes the facts.

## Alternatives considered
- **A code filter** (no breakout below 2x volume, enter only on the retest). The candles show no gain
  after costs, and Naveen does not want rules that block trades.
- **A code verdict per level.** The measured odds are too close to even to hand the AI a verdict; it
  also sees news, order flow and the order book, which candles do not hold.
- **A table for level calls.** They already sit in the stored verdict (JSONB). Scoring on demand means
  a changed scoring rule also applies to old calls.

## Consequences
- A few hundred more input tokens and about 100 to 200 output tokens per read, inside the $5 cap.
- We will know within days whether the AI reads levels better than a coin flip. If its record stays
  near half, level calls should not drive trades.
- Historical order flow is not available, so "who is pushing" at a level is judged live, not measured.
- Stop distance stays with ADR-0118.
