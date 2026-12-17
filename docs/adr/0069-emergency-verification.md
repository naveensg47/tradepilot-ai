# ADR-0069: Emergency closure verification

**Status:** Accepted (2026-12-16). Proposed by ChatGPT (Sprint 01 A5, PR #108); reviewed and
corrected by Claude; Naveen asked for the fixes and the merge.

## Context
The kill switch (and the phone panic button) closed positions and cancelled orders, then reported
what the exchange *acknowledged*. An acknowledgement is not a flat account: a close can be
rejected later, an entry can fill between the cancel and the close, and a read can fail. A panic
summary that says "closed" when something is still open is worse than no summary.

## Decision
1. **Verify, do not trust acknowledgements.** After closing and cancelling, the kill switch reads
   open orders, then positions (positions last, so a fill during the read still shows).
2. **One more close, never a loop.** A position still open at that first check gets exactly one
   more reduce-only market close (deterministic client id per pass, so it is never doubled).
3. **Final check after a short pause** (`tradepilot.discipline.kill-verify-pause`, default 500 ms)
   decides the summary: only symbols that are flat are listed as closed, only orders that are gone
   as cancelled, and everything still open is named with "close it on the exchange now". An
   unreadable final check lists nothing as done for that part.
4. **No entry mid-kill.** A shared `KillGate` lock: the kill marks the account killed and then holds
   the lock while it acts; a new entry takes the lock, re-checks the kill and only then sends.
5. Phone and web texts say "paused" and "confirmed", not "everything stopped".

## Alternatives considered
- **Report acknowledgements (before):** can claim closures that did not happen. Rejected.
- **Retry until flat:** an unbounded loop of market orders during an exchange incident can make
  things worse. Rejected in favour of one bounded retry plus a clear message.
- **Clear every "closed" line if anything remains** (first version of #108): hides the symbols that
  really closed. Replaced by per-symbol confirmation.

## Consequences
- A panic takes about half a second longer.
- A snapshot is point-in-time: reconciliation keeps guarding new entries afterwards.
- Flyway V38 was reserved for this work and is **burned** (never reuse it).

## Amendment 1 (2026-12-16, IR-13): keep protection, name unconfirmed entries

Two gaps in the panic flow (Development Requirements IR-13):

- **A position that would not close lost its stop.** The flow closes positions, then cancels every
  open order. When a close was refused, the cancel still removed that position's reduce-only
  exchange stop, leaving it open and unprotected. Now reduce-only orders are kept for any symbol
  whose close was refused, and for every symbol when positions could not be read at all. They are
  cancelled once the first check reads that market flat. Reduce-only orders can never open or flip a
  position, so keeping them is safe. The summary says "Its exchange stop was left in place" next to
  a position that is still open, and does not count those orders as stray.
- **An entry whose answer was lost could still fill.** A `PLACING` or `UNCONFIRMED` trade may reach
  the exchange after the kill looked, so "no open orders or positions seen" was not proof of flat.
  `UnresolvedEntries` (implemented over `trade` in execution) lists them, and each becomes a line in
  the summary ("…was sent but never confirmed by the exchange. It may still fill"), so the account
  is never called flat while one exists. If they cannot be read, that is said too.

Bounded retry, per-symbol verification and the kill gate are unchanged; still never a loop.
