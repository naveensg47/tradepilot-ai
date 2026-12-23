# ADR-0127: Safety modes cut the trade itself, not only the risk setting

**Status:** Accepted (2026-12-23; asked for by Naveen after the 23 December trade review)

## Context
Sleep mode (ADR-0052), Recovery mode (ADR-0110), a protected good day (ADR-0072) and a thin holiday
(ADR-0119) promise half-size trades. Each did it by halving the trader's *risk per trade setting*.

A trade's risk is the lowest of that setting and what the signal asks for (3%,
`tradepilot.signal.risk-pct`), then halved again for a weaker setup (ADR-0064). With the setting at
30%, half is 15% and two modes together make 7.5%. Both are above 3%, so the trade stayed at 1.5%.
On 23 December both modes were on and no trade got smaller. The tests missed it because they all used
the default setting, 3%, which equals what a signal asks for.

## Decision
1. **The cut is a share** (`risk/discipline/SizeCut`): one half per mode that is on, multiplied
   together. `DisciplineEngine` works it out next to the halved settings.
2. **`PreTradeGate` also takes the share from what the signal asks for.** The risk is
   `min(halved setting, share x requested)`, so the cut is exact for any setting and never applied
   twice. The final fence uses the same sum, so an approval from just before a mode came on is stale.
3. **The order is a share of its usual size** (`PositionSizer.sizeWithCut`). Contracts are the usual
   contracts times the share, rounded down. This also shrinks trades whose size is set by the leverage
   cap, where a smaller risk budget alone could change nothing.
4. **Never below one contract** when the usual size is at least one. ADR-0110 says the brake changes
   the size, never whether the autopilot trades. One contract is never more than the usual size.
5. **The trader sees it.** The trade's history says "2 contracts instead of the usual 5", and the
   status API's `riskPct` is the most a new trade really risks, not the halved setting.

The trader's own setting and its 50% maximum are unchanged.

## Alternatives considered
- **Lower the trader's setting or its maximum.** Rejected: both are Naveen's choices (ADR-0038).
- **Halve the final risk at the end of the gate.** It would halve twice when the setting is the
  lowest number, and shrink step by step after losses.
- **Skip trades that round to zero contracts.** Rejected: on a small account two modes together would
  silently stop some Bitcoin trades.

## Consequences
- With a 30% setting, a usual 1.5% trade becomes 0.75% with one mode and 0.375% with two.
- Rounding: a usual size of 3 contracts becomes 1. A usual size of 1 stays 1, so that trade is not cut.
- "No size increase after a loss" (ADR-0014) still holds. After a loss taken at a cut size, trades
  stay at or below that risk until the next win, even if the mode has ended.
- The shared Bitcoin and gold cap (ADR-0062) still measures against the trader's setting, so a high
  setting makes it loose too. Not changed here.
- Backtests do not model these modes, as before.
