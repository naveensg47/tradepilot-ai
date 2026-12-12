# ADR-0046: Trader feedback on AI calls (thumbs up or down plus a note)

**Status:** Accepted (2026-12-11; extends ADR-0037 own reads and ADR-0043 nightly review)

## Context
The scorecard (ADR-0036) judges a call only by its result. Naveen often sees more: a win that was
luck, a loss that was a sound idea, a short taken straight into support, a sweep the AI ignored.
He asked to rate any AI call with a thumbs up or down and a short note, and have the autopilot
learn from it.

## Decision
1. **One feedback per market read**, keyed by the read's id (`analysis_run.id`, the `decisionId`
   the scorecard and AI Insights already show). Calls and no-trade reads can both be rated, so
   "you should have taken this" is possible too. Table `call_feedback` (Flyway V27): verdict
   `GOOD`/`BAD`, optional note up to 500 characters, created/updated times. Giving feedback again
   overwrites it; it can be taken off.
2. **Straight into the next reads.** `RecentCalls` adds the trader's feedback of the last 7 days on
   that instrument (newest 6 lines) to every own-read brief, next to the AI's track record and the
   nightly lessons. No waiting for the night.
3. **Into the nightly review.** Feedback given since the reviewed day began is part of the facts,
   and the prompt asks the AI to weigh it and turn it into lessons. When the AI cannot write the
   review, the code puts the first two thumbs-down notes at the top of its plain notes.
4. **API** (signed-in user): `GET /api/v1/insights/calls/feedback?days=7`,
   `PUT /api/v1/insights/calls/{decisionId}/feedback` with `{"verdict":"GOOD"|"BAD","note":"..."}`,
   `DELETE /api/v1/insights/calls/{decisionId}/feedback`.
5. Feedback is advice for the AI, never a rule: it does not block trades or change risk limits.

## Alternatives considered
- **Feedback only on finished trades.** Rejected: missed trades and bad skips are as useful.
- **Fixed tags (late entry, wrong level...).** Rejected for now: a free note says more, and the AI
  reads plain words well. Tags can be added later from what notes repeat.
- **Turn thumbs-down into hard filters.** Rejected: Naveen wants no fixed strategy; the AI weighs
  feedback like a mentor's comment.

## Consequences
- A few extra lines in each brief (small token cost, inside the $5 cap).
- The trader's judgement now reaches the AI within one read and is remembered by the review.
- The UI needs thumbs buttons on calls (frontend follow-up, same API).
