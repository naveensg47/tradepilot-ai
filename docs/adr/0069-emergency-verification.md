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
