# ADR-0148: A new strategy starts on trial

**Status:** Accepted (2026-12-27; builds on ADR-0067, ADR-0136 and ADR-0144; daily idea picked by Naveen)

## Context
A strategy adopted from a search placed testnet orders from the next candle. The idea: when a new one
is swapped in, let it practise for three days first.

Two facts shaped the design.

- **When a swap really happens.** The 07:00 check replaces a strategy by itself only if that strategy
  was not picked by the trader (`AdoptionService.chosenByTrader`). For a hand-picked one it only
  suggests. So a trial only for automatic swaps would almost never run: most new strategies arrive
  through the Adopt button.
- **Three days prove very little.** Many strategies make no trade or one trade in that time. In the
  study of 2026-12-27, of 45 picks that made money in their first two months, 21 made money in the next
  two: a coin flip. A good start says next to nothing about later.

## Decision
- **Every strategy that is new to its place starts on trial**, whoever adopted it: a single strategy or a
  whole playbook. One that traded there before is not new and trades at once. Strategies adopted before
  this change have no trial row and carry on as they are.
- **On trial it places no orders.** Its signals are stored as `ON_TRIAL`, so they show in AI Insights.
  The AI is not asked. The market stays free for the other strategies and the AI, and the AI's own reads
  are not slowed down by a strategy that cannot trade (`StrategiesLead`).
- **Practice trades are a replay** of the real market's candles since the adoption, with full costs: the
  code the daily health check uses, run every hour. Hours in which the computer slept are caught up.
- **After three days it starts by itself**, also without a single practice trade. It keeps practising only
  while its finished practice trades lost 2R or more together (R is the amount risked on one trade). One
  losing trade never holds it back.
- **The trader decides in the end:** "Start trading now" ends the trial at any time.
- The strategy it replaces stops at once, as before. During a trial that place makes no orders.

Settings: `TRADEPILOT_STRATEGY_TRIAL_DAYS` (3; 0 switches trials off for strategies adopted from then
on), `tradepilot.research.trial.max-loss-r` (2). Storage: table `strategy_trial` (V79).

## What the trial can and cannot do
It can catch a strategy that fails badly from the first day. It cannot show that a strategy is good, and
the app says so on the card. The 2R limit is a judgement, not a tested number.

## Alternatives considered
- **Ask for a profit after three days.** Would turn away many sound strategies after one ordinary loss
  and wait forever for those that rarely trade.
- **A longer trial.** Even two good months did not predict the next two, so more waiting mostly costs trades.
- **Follow practice trades live, candle by candle.** Loses every trade that starts while the Mac sleeps
  and needs a second trade manager.
- **Keep the old strategy trading during the trial.** Two strategies in one place would need new rules for
  who trades. The replaced one was usually weak or no longer wanted.
- **Only automatic swaps.** Hardly ever happens, see above.

## Consequences
- Three days fewer trades after each change of strategy, unless it is started early.
- Practice fills are simulated, so real testnet results can differ.
- A gold strategy adopted on a Friday spends most of its trial in a closed market.
