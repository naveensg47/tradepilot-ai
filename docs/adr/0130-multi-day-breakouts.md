# ADR-0130: Multi-day breakouts on the testnet, one at a time

**Status:** Accepted (2026-12-24); the rule's numbers and "one at a time" are changed by ADR-0145

## Context
The goal is 70 to 80% winning trades. A study on 2026-12-24 measured where the autopilot stands:

| Question | Answer |
| --- | --- |
| 64 closed trades | 48% won; a small gain before fees became a loss after them |
| Did the first target come before the stop? (143 signals) | 48%, against 47% for random entry times with the same distances |
| Level calls (turn back or break, 73 scored) | 44% right; 50% is guessing |
| Filters on short trades, 420 days of Bitcoin and 8 months of gold | none beat its costs on months it was not fitted on |

Costs shrink when a trade is larger and slower, and the best lead was a breakout held for days.
Naveen asked for these as real orders, two to three a week, ending when the expected move is
reached. The versions tried on past prices, Bitcoin over 3 years and gold over 8 months, with fees,
slippage and funding taken off (R is the amount risked):

| Rule: close beyond the 5-day range | Trades | Won | Average | A week | Usual length |
| --- | --- | --- | --- | --- | --- |
| Stop 3 day ranges, target half of it | 94 | 76% | +0.08 R | 1.1 | 6 days |
| **Stop 2 day ranges, target half of it** | **186** | **74%** | **+0.07 R** | **2.1** | **2.5 days** |
| Stop 2, target a quarter of it | 306 | 83% | +0.01 R | 3.5 | 20 hours |
| Stop 1, target half of it | 393 | 70% | -0.01 R | 4.5 | 15 hours |
| Stop 2, target half, closed after 5 days | 273 | 59% | 0.00 R | 3.1 | 2.5 days |
| Close beyond the 1-day range instead, stop 1 | 668 | 67% | -0.05 R | 7.5 | 18 hours |

More trades, nearer targets and time limits all gave the profit back to costs.

**The evidence for the chosen rule is still weak.** The 90% range of its average is +0.01 to
+0.13 R, but it was picked from many versions, which flatters it, and on Ethereum, Solana and XRP the
same rule made nothing (-0.01 R).

## Decision
1. **The rule** (`MultiDayRule`): when a 1 hour candle closes beyond the high or low of the 120
   candles before it, enter that way, stop 2 average day ranges away (averaged over 14 days), target
   at half of that. No AI call.
2. **Through the same door as every trade.** The rule publishes a normal signal, so the discipline
   gate, sleep and recovery modes, sizing, the kill switch, the exchange backstops and Telegram all
   apply. The one exception is the minimum signal score, which grades the AI's setups and has nothing
   to grade here. The size is the full risk per trade, not the half size of a weaker AI setup.
3. **Testnet only**, checked before each signal. Real money needs its own decision.
4. **One at a time** (`max-open: 1`), Naveen's choice. An exchange account holds one combined position
   per market, so a second trade there would mix the stops of both. With one on each market, each
   would have been taken about 75% of the time. One at a time gave 1.3 trades a week, 73% won and
   +0.06 R, and one market always stays free for the AI's trades.
5. **Only the stop or the target ends it** (exit plan `MULTI_DAY`): no partial exit, trailing stop,
   time limit or early exit, and it is held over the weekend, as tested. The weekend gap prep
   (ADR-0120) leaves it alone. No quick second try after its stop.
6. **A switch on the Trades page.** Off starts nothing new; a running trade keeps its stop and target.
7. These trades are named "5-day breakout, fixed rule, not the AI" (ADR-0129) and stay out of the AI's
   scorecard, because they say nothing about its calls.

## Alternatives
- **Practice trades without orders**, the first version of this change: Naveen wants real orders.
- **One on each market:** about 2 a week, but few quick trades would be left.
- **A separate Delta sub-account** for these trades: nothing would block anything, but the app works
  with one key today, so it is a larger build. The natural next step if the rule proves itself.
- **Two trades on one market in one account:** our stops would act on the combined position and could
  close or leave open the wrong part.

## Consequences
- About one trade a week, not two to three. More would need looser rules that lost money, or the
  second account.
- A loss costs about two wins, so under about 68% winners the rule loses money. It takes some months
  and 30 or more trades to see whether it works.
- The smallest Bitcoin order can be too large for a small wallet when Bitcoin moves a lot, because the
  stop is wide. The trade is then refused with that reason, as any other.
- While one runs, the AI cannot trade that market, and it counts toward the most open trades allowed.
- The app must be awake when the hour closes. A breakout seen late starts nothing; if the price closes
  beyond the range again in a later hour, that starts the trade.
- The Java rule gives the study's trades on the study's candles: 138 of 186 won.
