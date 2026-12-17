# ADR-0076: Discipline profit per mode, and a good day that follows the trades

**Status:** Accepted (2026-12-16; IR-17 decided by Naveen, IR-18 engineering)

## Context
The discipline layer reads one `TradeLedger`. `AutopilotTradeLedger` (Phase 2c) added paper and
real trades together, so "switching modes never resets today's counters". For profit that mixed
two economies: a paper loss could stop real trading, a paper win could halve real size, and the
total was measured against the *current* mode's equity (the wallet in exchange mode, the paper
equity otherwise). Sprint 00 / Phase 6 flagged this (IR-17). Naveen chose on 16 Dec 2026:
**separate per mode** — paper results count only toward paper limits and real results only toward
real limits, each against its own balance.

Separately (IR-18), the good day (ADR-0072) was decided at each 15-second evaluation from today's
*current* total. A win that passed the level followed by a loss before the next evaluation never
protected the day, and the `GOOD_DAY_PROTECTED` event was written by "check, then insert", so two
racing evaluations (the scheduler and a pre-trade check, or two instances) could write it twice.

## Decision
1. **Profit per mode.** `AutopilotTradeLedger.realizedPnlSince` and the new
   `peakRealizedPnlSince` read only the account's current mode. Equity was already per mode. The
   daily loss limit and the good day therefore compare one mode's profit with that mode's balance.
2. **Counts stay combined.** Trades today, the losing streak (cooldown) and open trades (position
   limit, shared risk cap) still add both modes up. Naveen's decision covered the profit limits;
   counts and exposure are about behaviour and risk, and combining them is the safer reading.
3. **A triggered protection holds across a switch.** A day already locked (`LOCKED_FOR_DAY`) or a
   good day already protected (`GOOD_DAY_PROTECTED`) stays until midnight after a mode switch.
   Switching modes can never be used to escape a protection; it only changes which profit is
   measured from then on.
4. **The good day follows the trades.** `TradeLedger.peakRealizedPnlSince` is the highest running
   total of the day's closed trades in close order (SQL window `SUM(...) OVER (ORDER BY closed_at,
   id)`). The day is protected when that peak, or the current total, reaches the level. A win then
   a loss between evaluations protects the day; a loss then a win below the level does not.
5. **Written once, atomically.** `DisciplineRepository.appendOnceSince` takes a
   transaction-scoped advisory lock on (account, event type), checks, and inserts. No new unique
   index, so **no migration**.

## Alternatives considered
- *Keep combined* or *real trades only*: offered to Naveen; he chose separate per mode.
- *Separate counts too*: would let a mode switch reset the day's trade count and losing streak,
  which is the emotional pattern the discipline layer exists to stop.
- *A unique index on the good-day event per day*: needs a migration and a day key in a time zone;
  V42 is being claimed by IR-01, and an advisory lock gives the same guarantee for this writer.
- *Persist the activation at the moment a trade closes*: needs a hook in every ledger's close path
  in two modules. Deriving it from the stored trades gives the same answer, survives restarts by
  construction and needs no new write path.

## Consequences
- After a switch from paper to exchange on a day with paper losses, real trading is no longer
  locked by those losses (unless the day was already locked before the switch, see 3).
- Status meters show the current mode's profit today.
- The good day cannot be missed between evaluations; the level is still computed from the balance
  at the reset, and the stored event keeps the protection if the level later moves.
- Delivery of the event alert is unchanged (`AlertPoller` reads `discipline_event`).
