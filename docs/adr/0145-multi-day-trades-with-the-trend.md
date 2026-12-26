# ADR-0145: Multi-day trades go with the 50-day trend and aim twice as far as the stop

**Status:** Accepted (2026-12-26; changes the rule of ADR-0130, sections 1 and 4)

## Context
Naveen wants as many good trades as possible. On 2026-12-26 about 45 entry rules were tested, each
with 15 ways to exit, on 1 hour candles: Bitcoin 3 years, gold 2 years (COMEX futures until Delta's
contract started in April 2026). Fees, spread, stop slippage and funding were taken off. The rules
were compared on the older months first and then on months not used for that (Bitcoin 2026, gold from
17 April 2026), on 10 other coins, and the trend itself on daily prices (Bitcoin from 2015, gold from
2005). 1R is the amount risked.

| Finding | Detail |
| --- | --- |
| Going with the trend helps | Trades with the 50-day trend did better than trades against it on Bitcoin, gold and the other coins, buys and sells alike |
| The exact entry hardly matters | Random entries on the trend's side did about as well as breakouts |
| Betting against a big move loses | Every version, on both markets |
| A near target gives the profit away | The rule of ADR-0130 took its target at half the stop |

The old and the new rule on the same prices:

| | Trades | Won | Average | Since January 2025, one trade per market |
| --- | --- | --- | --- | --- |
| ADR-0130: stop 2 day ranges, target half of it | 318 | 72% | +0.05R | +10R, 2.3 trades a week |
| **New: with the 50-day trend, stop 1 day range, target twice that** | **208** | **43%** | **+0.23R** | **+43R, 1.6 trades a week** |
| The new rule, one trade at a time | | 38% | +0.09R | +9R, 1.1 trades a week |

On the unseen months the new rule made +0.22R (70 trades, 90% range -0.10 to +0.48R). On the 10 other
coins it made +0.05R (1,334 trades). With doubled fees Bitcoin still made +0.08R.

## Decision
1. **Trend:** a buy must close above the average price of the last 50 days, a sell below it. The rest of
   the start stays: an hourly close beyond the 5-day high or low.
2. **Exit:** stop 1 average day range away, target twice as far. Still nothing else ends the trade.
3. **One on each market** (`max-open: 2`). One at a time missed most of the profit.
4. Everything else of ADR-0130 stays: testnet only, no AI, the same safety checks and sizing.

## Alternatives
- **Trend over 20, 30 or 100 days, a 3 or 10 day range, target 1, 1.5 or 3 times the stop:** all made
  money too. The chosen numbers sit in the middle of them, not at the best one.
- **Target 3 times the stop:** more profit in the past, but only 1 in 3 wins and trades last for weeks.
- **Buys only for gold:** over 20 years gold sells had no edge, but in the last 2 years they did.
- **A trend filter on the AI's own trades:** Naveen does not want rules that block those trades.

## Consequences
- **Fewer trades win: about 43 in 100, not 72.** This goes against the 70 to 80% goal of ADR-0130,
  because at that win rate the wins were too small to pay for the losses. Up to 8 losses in a row
  happened in the past.
- **The evidence is better, not proof.** Many versions were tried, which flatters the results, gold rose
  strongly in these years, and the range on the unseen months includes zero. Judge it after 30 trades.
- The stop is half as far away, so a Bitcoin trade is refused as too large for a small wallet less
  often.
- With both markets taken, the AI and the adopted strategies get fewer chances.
- The rule needs 1,201 hourly candles; 90 days are stored. `TRADEPILOT_MULTI_DAY_MAX_OPEN=1` goes back
  to one at a time.
- Open trades keep the stop and target they started with.
