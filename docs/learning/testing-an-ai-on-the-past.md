# Learning note: testing an AI on the past

Built with ADR-0137. Read it next to `backend/modules/backtest/.../aitest`.

## Two ways to cheat without noticing
**Look-ahead** is when the test uses something that was not known yet, such as the hourly candle that
is still open. `PastCandles` is the only door to the candles and takes the moment as an argument, so
no caller can forget the check. `PastReaderTest` changes every later candle and expects the same read.

**Memory** is special to language models: they may have read about the move. No code can remove that,
so the test uses only days after the training data ends.

## What does "better than chance" mean?
If the market rose 60% of the time, an AI that always says "up" is right 60% of the time and knows
nothing. `Scoreboard` therefore computes what luck gives for the same mix of calls. For trades,
random entries with the same stop and target play that part.

## Why so many moments?
The luck in a share shrinks with the square root of the count. Four times the moments halve it. That
is why 100 moments cannot show a 5 point edge, however the numbers look. Looking at many results
also finds a lucky one sooner or later, so the bar is higher than in a single test.

The trades of one answer move together, so the *answer* is counted, not each trade.

## Patterns used
- **Port and adapter:** `PastReadJudge` is the port; `ClaudePastReadJudge` knows Anthropic's API. Tests
  use a fake that costs nothing.
- **Reserve, then act:** money is written down before it is spent. After a crash the app may count
  too much, never too little.
- **Small steps from the database:** `AiTestService` does one step a minute and reads its state from
  the tables, so a restart carries on where it was.
- **Test the tester:** feed the scorer random answers. If it finds skill there, the scorer is wrong.

## Try it
1. Read `ScoreboardTest`, then change `SURE` from 2.6 to 1 and see which verdicts change.
2. Add a third version in `PastReadPrompts` and compare it on 50 moments.
