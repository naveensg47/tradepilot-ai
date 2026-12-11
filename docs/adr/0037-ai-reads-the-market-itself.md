# ADR-0037: The AI reads the market itself and plans its own stop and targets

**Status:** Accepted (2026-12-11; builds on ADR-0029 code candidates, ADR-0035 price action and
ADR-0034 real-market candles; changes ADR-0014 "code computes every price" for this one path)

## Context
After ADR-0035 the autopilot still asked the AI only when code found a setup. Replays on ten weeks of
real gold candles showed every fixed rule set losing after fees. When we suggested hunting for one
rule set that wins, Naveen pushed back (2026-12-11):

> You don't need to have a single strategy and apply it ... there are a lot of factors involved,
> market sentiment, news, candle formations, which always depend on the current world. The idea is
> that you adapt to the current market and provide a trade. There are daily supports, resistances,
> candles.

He also chose, on the decision card, to trade freely on the testnet and learn daily: many calls,
scored by the scorecard (ADR-0036), and real money only after weeks of profit after fees.

## Decision
1. **The AI reads the market itself when code has nothing to ask about.** For each instrument in
   `tradepilot.signal.ai-led.symbols` (gold by default), at the clock pace `every` (15 minutes by
   default), the pipeline no longer stores a code skip (no setup, choppy market, big picture
   against it). It asks the AI with no code candidate and a brief of the trader's limits instead. An
   adopted strategy or playbook (ADR-0031, ADR-0032) is respected: when one is in force, its skips
   stand.
2. **The AI plans its own trade.** Prompt `setup-judge-v6` drops "never give prices". On its own
   read the AI gives a stop just beyond the level or candle that proves it wrong, and TP1 (the first
   level, the minimum points it expects to capture), TP2 and TP3. The answer schema gains
   `stopPrice` and `target1Price` to `target3Price`; `SetupJudgement.plan` carries them
   (`AiTradePlan`).
3. **Code checks every price; the AI never sizes.** `SetupEvaluator.evaluateAiPlan` checks the
   conviction minimum, the stop on the losing side (widened to the style's noise floor, rejected
   beyond the style's widest stop), the targets on the winning side, TP1 at least
   `min-first-target-points` (gold 5, about 3 points of costs plus a margin), and the final target
   paying the style's minimum reward-to-risk. Missing or out-of-order TP2 and TP3 are filled in. The
   size comes from the risk per trade; the discipline layer (daily loss, trades per day, cooldown,
   news blackout) and the kill switch still guard every entry.
4. **Budget.** Own reads stop at `budget-share` (80%) of the $5 daily AI budget, so code candidates
   can still be judged late in the day. Gold every 15 minutes is at most 96 calls a day, about $3.80
   at the estimated $0.04 a call; the weekend pause removes about two days a week.
5. **History calibrates; it does not gate.** Own reads cannot be replayed (they need the AI), so the
   backtest keeps replaying code setups. The scorecard measures every own-read call live on the
   testnet; a follow-up feeds the recent scorecard back into the brief so the AI learns from its own
   results daily.

## Alternatives considered
- **Search history for one winning rule set and trade only that.** Rejected by Naveen: markets
  change with news and sentiment, and no fixed rule set survived real-data replays after fees.
- **Ask the AI at every candle of the style (every 5 minutes for Scalp).** 288 calls a day for gold
  alone, which is over the $5 budget. Every 15 minutes, aligned to the clock, fits.
- **Let the AI also size the trade.** Rejected: size is risk control and stays in code (ADR-0014).
- **Keep code levels and let the AI only choose the direction.** Code levels were what blocked
  trades on fast days (stops from distant swings, targets beyond the next level). The AI reads the
  levels from the same price action read and places them the way a trader would.

## Consequences
- More calls and more trades on the testnet, with a lower expected win rate (Naveen accepts 65-70%).
- The stored judgement now holds the AI's prices, so the screen can show them next to the checked
  plan.
- Turning it off (`TRADEPILOT_AI_LED=false`) restores ADR-0035 behaviour exactly.
- Real money stays off (`tradepilot.trading.live-enabled: false`) until the scorecard shows weeks
  of profit after fees.

## Amendment 1 (2026-12-11): the AI learns from its own calls
The brief of every own read now ends with the AI's track record on the instrument over the last 7
days, from the scorecard (ADR-0036): finished calls, wins, losses, win rate, net points, how often
TP1, TP2 and TP3 were reached, the split by direction and by kind of setup, and the last 6 results.
The AI is told to lean on what worked and be pickier where it lost, without stopping after a few
losses. This is the daily learning Naveen asked for: no rule set is tuned, and the AI's read
changes with its results. A failure to read the record never blocks a read (`RecentCalls`).
