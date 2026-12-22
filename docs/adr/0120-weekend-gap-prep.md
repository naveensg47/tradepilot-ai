# ADR-0120: Get gold trades ready for the weekend gap

**Status:** Accepted (2026-12-22; daily idea approved by Naveen). A narrow exception to ADR-0116.

## Context
Real gold closes on Friday at 17:00 New York and reopens on Sunday at 18:00. News in between shows up
as a gap: the first price can be far from the last one, beyond a stop. The weekend pause (ADR-0048)
stops new trades but leaves open ones exposed.

**This closes trades at a set time, and ADR-0116 says trades are never closed because of timing.**
Naveen asked for that rule on 2026-12-21 and approved this idea on 2026-12-22. The exception is
therefore as small as it can be:
- only markets that really close at the weekend (`market-hours.weekly`: gold). Bitcoin trades all
  weekend and is never touched;
- only in the last hour before that close;
- only trades that are losing or flat. A winner stays open;
- it has its own switch.

A trade is closed for the price risk of the gap, not because it is taking too long.

## Decision
1. **When:** `WeekendPrep` finds the market's last close before the weekend, holidays included. Before
   Christmas 2026 that is Thursday 24 December 13:45 New York, reopening Sunday 27 December 18:00.
   Before New Year it is Thursday 31 December 17:00, reopening Sunday 3 January 18:00.
2. **In the hour before (`weekend-prep.lead`)**:
   - no new trade opens on that market;
   - a trade whose profit is under the larger of its fees and 0.25 R is closed at market
     (`ExitReason.WEEKEND_CLOSE`, "Closed before the weekend");
   - any other trade gets its stop moved once, to keep half of the open profit and never less than
     break-even plus fees. A stop that is already tighter stays.
3. Trades from an adopted strategy are included: the gap does not care who planned the trade.
4. **Switch:** Settings > Quiet markets, on by default.

## Alternatives considered
- **Close every gold trade.** Simple, but ends winners a swing is meant to hold.
- **Only tighten stops.** On a losing trade there is nothing to tighten, and a gap jumps over it.
- **Bitcoin too.** It has no closing hour, so no gap of this kind.
- **Cut every trade in half.** Leaves half of a losing trade exposed.

## Consequences
- **A tighter stop does not protect against the gap itself.** If gold reopens beyond it, the trade
  closes at the first price available. It limits what is given back before the close and on a small
  gap.
- Delta's gold perpetual keeps trading on weekends with a thin book. CME has also offered a small
  1-ounce gold future around the clock since July 2026, but its main contract still closes.
- Backtests and the day replay do not model the prep (ADR-0083).
