# ADR-0118: Stops with room for a normal pullback and the costs, and the AI's own plan on every trade

**Status:** Accepted (2026-12-22; Naveen: "since yesterday it took around 20+ trades, do analysis and
improvise and learn", and "most of the trades lost because the SL was very near and many times trades
go sideways or backtest before going big")

## Context
The review covered testnet trades 45 to 66 (2026-12-21 08:21 to 2026-12-22 06:30 IST): 22 trades,
9 won, 13 lost, net -$18.81, of which $12.04 was fees.

| Costs compared with the stop distance | Trades | Won | Net |
| --- | --- | --- | --- |
| More than a third | 15 | 5 | -$18.42 |
| A third or less | 7 | 4 | -$0.38 |

(Costs = round-trip fees with tax plus usual stop slippage: about 63 points on Bitcoin at 45,000 and
1.15 on gold.)

1. **Stops too tight for the costs.** Trade 65 had a 79 point Bitcoin stop with 63 points of costs;
   trade 64 a 1.7 point gold stop with 1.15. ADR-0113 counted the costs in the size, which keeps a
   loss near the plan (average stop-out 1.32 times the plan before, 0.93 after), but the costs still
   take most of what a trade can win.
2. **The AI's plan was thrown away on code setups.** When code found the setup, the AI only confirmed
   it, and code's 5 minute scalp was traded with its own stop. After the restart at 23:37 IST three of
   the five trades (62, 64, 65) went this way: no trade type was stored, the top-down scalp check of
   ADR-0116 did not run, the bigger charts were not in the request, and the AI's new map ideas were
   dropped (since 2026-12-18, 22 answers on candles with a code setup gave 39 ideas that never
   reached the map). On trade 64 the AI's stop was "4.0", a nonsense price that went unnoticed
   because it was not used.

**Wider check.** Code's own price action setups replayed on the stored candles (10 September to 22
December, both markets, overlapping repeats thinned out, full costs, half off at TP1, stop then to
break-even; a candle touching both stop and target counts as a stop):

| Closest stop on 5m setups | Setups | Stopped out | Average result |
| --- | --- | --- | --- |
| As live: 0.75 average 5m ranges | 2122 | 66% | -0.60R |
| 3 times the costs | 1650 | 61% | -0.35R |
| 3 times the costs and 1 average 15m range | 1150 | 56% | -0.31R |
| **3 times the costs and 1.25 average 15m ranges** | 907 | 51% | -0.25R |
| 3 times the costs and 1.5 average 15m ranges | 757 | 48% | -0.22R |

The chosen rule improved both halves of the period and both markets. Setups found on bigger charts
with no stop floor: 15m -0.32R (Bitcoin) and -0.21R (gold), 1h -0.12R and -0.14R (82 and 110 setups).
Before costs every row is close to zero: code's setups have no edge of their own.

**How far price pulls back first.** Of the 5m setups that reached the scalp target (200 points on
Bitcoin, 10 on gold) within a day, half first went 166 points (Bitcoin) or 6.3 points (gold) the wrong
way: 0.8 and 1.1 average 15m ranges. The reviewed Bitcoin stops were 79 to 171 points. This confirms
Naveen's reading.

On the 111 stored signals the same rule keeps 62 and moves the average from -0.38R to -0.23R; the
sample is small and the margin of error is about 0.2R.

## Decision
1. **A floor under every stop** (`StopFloor`), the larger of:
   - **a normal pullback**: `TradeStopFloor` takes 1.25 average ranges of the 15m chart
     (`tradepilot.signal.pullback-room`, env `TRADEPILOT_PULLBACK_ROOM`);
   - **the costs**: `CostStopFloor` (execution, from `TradingCosts`) takes 3 times the round-trip costs
     (`tradepilot.trading.stop-floor.cost-multiple`, env `TRADEPILOT_STOP_COST_MULTIPLE`), about 190
     points on Bitcoin and 3.5 on gold now.

   A closer stop is widened, the size shrinks and the money at risk stays the same. The final target
   must still pay the type's minimum reward-to-risk, so a small move is skipped. It applies to the
   AI's plans, ready trades, re-entries and code setups. Adopted strategies keep their tested points.
2. **The AI's own plan is traded on code setups.** The request for a code candidate now carries the
   same limits and bigger charts as the AI's own read (prompt `setup-judge-v15`). When the AI confirms
   with its own plan, `TypedPlanCheck` checks and types that plan. Without one, code's plan is used,
   with its trade type and the top-down scalp check. Its map ideas and cancels are applied too.
3. **The brief shows the floor**: each type's stop range starts at it, and the prompt says why.

## Alternatives considered
- **Skip trades with tight stops instead of widening them.** Cut losses most on the past signals, but
  it was picked after seeing them, and it blocks trades whose bigger target can carry a wider stop.
- **Stop trading code setups.** They have no edge on their own, but the AI's choice among them has too
  few trades to judge. Revisit once trades exist under this ADR.
- **A higher 5m floor for scalps (1.0).** No measurable gain on top of the cost floor.
- **1.5 or 2 average 15m ranges.** Slightly better on average, but not clearly beyond the margin of
  error, and it leaves far fewer trades to learn from. The setting can be raised later.

## Consequences
- Fewer trades (about 40% of the past signals would be skipped) and smaller sizes.
- **This makes losses smaller; it does not show a profit.** Every tested rule is still negative. The
  autopilot should stay on the testnet.
- Requests for code setups are longer, so each costs more of the $5 a day AI budget. The floor removes
  some of them before the AI is asked.
- The backtest engine and strategy search do not use the floor yet.
