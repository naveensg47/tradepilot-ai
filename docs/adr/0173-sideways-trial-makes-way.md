# ADR-0173: The sideways trial's trade makes way for other trades

**Status:** Accepted (2026-12-29). Changes one alternative and one consequence of ADR-0146.

## Context
An exchange account holds one position per market. A sideways trial trade is one contract, worth a few
cents of risk, yet it kept every other trade out of its market for up to 24 hours. ADR-0146 accepted that.

On 29 December the first trial trade, a gold buy risking about $0.04, was opened at 16:00 India time. At
17:30 it blocked a gold sell of an adopted strategy, and it could have blocked gold until 16:00 the next
day. A test this small should not cost real opportunities.

## Decision
1. **A trade that is ready ends the trial's trade.** This holds for adopted strategies, multi-day trades
   and the AI's own trades. News trades are the exception, see 6.
2. **Only when nothing else is in the way.** The trial's trade ends only if the open trade is the gate's
   single objection. A signal that also fails the score, a pause or a risk limit changes nothing.
3. **Close first, open after the exchange confirms.** `TrialMakesWay` closes the position at market, or
   cancels a waiting entry, then compares with the exchange about once a second, up to 6 times. The new
   trade goes on only when the trial's trade is recorded as finished and the account matches the exchange
   with no order left over. Then the whole gate runs again.
4. **No confirmation, no new trade.** The signal is then stored as blocked, as before.
5. **Never the other way round.** A trial signal does not end any trade, and no other kind of trade makes
   way for another.
6. The strategies' and multi-day rules' own early check for a taken market ignores the trial's trade, or
   their signals would never reach the gate. The news trade keeps its early check: it has only seconds,
   and waiting for a close would make it late. The trial keeps its own check too.
7. The trade shows "Closed to make room for another trade" (`MADE_WAY`).

## Alternatives
- **Leave it (ADR-0146):** simple, but the blocked signal shows the cost is real.
- **Send both orders at once, or one larger order that turns the position around:** faster, but the two
  trades would mix on the exchange, and their stops and results with them.
- **Stop the trial:** Naveen wants to see how it does.
- **Let any stronger trade replace a weaker one:** there is no evidence yet which open trade is weaker.

## Consequences
- A new trade on a market held by the trial starts a few seconds later than usual.
- If the new order is then refused or never fills, the trial's trade is gone anyway.
- An early close counts in the trial's results with what it really made or lost, also for its brake at
  -3R and the review after 10 trades. So the trial measures the rule as used here, not the rule alone.
- The pre-trade check holds the account's entry lock while it waits, so another signal of the same account
  waits those seconds too.
