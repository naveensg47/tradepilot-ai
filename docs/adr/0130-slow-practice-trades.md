# ADR-0130: Slow multi-day trades, as practice first

**Status:** Accepted (2026-12-24)

## Context
The goal is 70 to 80% winning trades and a price that reaches the level the AI names. A study on
2026-12-24 measured where the autopilot stands:

| Question | Answer |
| --- | --- |
| 64 closed trades | 48% won, $26.18 lost after $30.80 of fees |
| Did the first target come before the stop? (143 signals) | 48%, against 47% for random entry times with the same distances |
| Level calls (turn back or break, 73 scored) | 44% right; 50% is guessing |
| Filters on short trades, 420 days of Bitcoin and 8 months of gold | none beat its costs on months it was not fitted on |

So a high win rate cannot come from moving targets closer: with 69% winners that way, the money was
still lost to costs. Costs shrink when the trade is larger and slower. The best lead was a multi-day
breakout with a wide stop: 71 of 94 trades won (Bitcoin 54 of 73 over 3 years, gold 17 of 21 over 8
months), +0.08 times the amount risked per trade after fees, slippage and funding.

**That is weak evidence.** The 90% range of the average is -0.03 to +0.19, so it may be luck. For
gold, entering at the breakout's close instead of the next open, almost the same price, gave 14 of
21. All eight versions tried (four look-back lengths, two groups of markets) were positive, and
random entries with the same levels lost.

## Decision
1. **Follow the rule on new prices**, for Bitcoin and gold, on closed 1 hour candles:
   - start when a candle closes beyond the high or low of the 120 candles before it; enter at the
     next open; one trade per market at a time;
   - stop 3 average day ranges away (the day range averaged over 14 days), target at half of that;
   - the stop counts when one candle touches both; a jump over the stop closes at the worse price;
   - 0.14% (Bitcoin) or 0.03% (gold) in fees and slippage, and 0.01% funding per 8 hours, always
     counted as paid.
2. **Practice only: no orders.** The code sits in the `tracker` module, which has no way to reach the
   exchange. Delta merges all contracts of one market into one position, and the safety gate allows
   one trade per market. A real testnet order held for five days would therefore block the
   autopilot's own trades on that market, or mix its stops with theirs.
3. **A switch on the Trades page** (`PUT /api/v1/autopilot/slow-trades`). Off means no new trade; an
   open one is followed to its end, so the record leaves nothing out.
4. **A checkpoint per market**, so hours the computer slept are caught up from stored candles.
   Prices from before the first check never start a trade.

## Alternatives
- **Testnet orders now:** see decision 2. It needs a second Delta account, or giving a market to the
  slow trades. Also, a Bitcoin stop this wide risks about $7 on the smallest order, too much for the
  present balance.
- **The other lead, a 2 range stop that trails:** a better average (+0.16) but only 41% winners, and
  it vanished with a slightly wider stop.
- **Take breakouts out of the AI's setups:** they did worst in the stored trades (25% of 28), but the
  long history does not confirm it.
- **Wait and do nothing:** new prices are the only honest test left, and it costs nothing to run.

## Consequences
- Expect about one trade a week, so it takes months, not days, to tell skill from luck. After about
  30 finished trades the result is worth a look; it is still not proof.
- One loss costs about two wins. Fewer than about 68% winners would lose money.
- The numbers in `application.yml` are the tested ones. Changing them starts a different rule and the
  record no longer compares with the study.
- The Java rule was run on the study's candles and gave the same trades: 54 of 73 and 17 of 21.
- Sending orders for these trades is a new decision and needs Naveen's yes.
