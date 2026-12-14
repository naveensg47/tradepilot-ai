# ADR-0056: Trade journal notes that teach the nightly review

**Status:** Accepted (2026-12-14; Phase 5, builds on ADR-0043 nightly review and ADR-0046 feedback)

## Context
Phase 5 plans a trade journal. The numbers of a trade are already stored; what is missing is what
the trader saw ("stopped by the CPI spike", "entry was late", "good exit"). Naveen does not trade by
hand, so a journal is only worth having if it makes the autopilot better. The nightly review
(ADR-0043) already reads the trader's thumbs up or down on AI reads (ADR-0046) and turns them into
lessons that every next read sees.

## Decision
1. **One note per trade**, up to 1000 characters, plus up to 5 short tags (lower-case, spaces
   become dashes, for example `news`, `late-entry`). Table `trade_note` (Flyway V32), written by
   the `journal` module. Any of the account's trades can be noted, open or closed; an empty note
   with no tags removes it.
2. **Fed into the nightly review.** `signal.review` gets a port `TraderTradeNotes`; its JDBC
   implementation reads notes changed since the start of the reviewed day (at most 20) with the
   trade's instrument, side, status and result, and adds them to the facts under "The trader's
   journal notes on trades (weigh it heavily)". The lessons the review writes then reach every
   following AI read, as with call feedback. No extra AI call.
3. **API:** `GET` / `PUT /api/v1/journal/trades/{id}/note` and
   `GET /api/v1/journal/notes?tradeIds=1,2,3` for the Trades list. Someone else's trade answers
   404, the same as an unknown one.

## Alternatives considered
- **Free-form journal entries not tied to a trade:** harder for the AI to use; a note on a trade
  comes with its numbers.
- **A fixed tag list:** easier to count but too rigid for now; free tags are normalised so counts
  still work later.
- **Feeding notes straight into every AI read:** costs tokens on every read; the nightly review
  already condenses feedback into short lessons once a day.

## Consequences
- Notes written today are read by tomorrow morning's review (06:30 IST).
- The journal module now writes one table; trades themselves stay owned by execution.
