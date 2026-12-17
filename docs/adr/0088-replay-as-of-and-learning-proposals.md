# ADR-0088: Replay as of a moment, actual against hypothetical, and learning proposals

**Status:** Accepted (2026-12-17; roadmap item R17, scoped from the requirement document's short
description because the Phase 6 file it cites is not available)

## Context
R17, "Replay and learning extensions": reuse the day replay (ADR-0066), add as-of evidence and
private, versioned learning proposals. Acceptance: no future OHLC in as-of mode, actual against
hypothetical, and no automatic adoption.

The day replay sends a whole past day, including every plan's "what if left to expiry" result,
which is worked out from later candles. Seen at 10:15, that result is hindsight. Ideas the trader
takes from a replay have nowhere to live except memory.

## Decision
1. **As-of mode on the same endpoint.** `GET /api/v1/reports/day-replay?symbol&date&asOf=<instant>`
   cuts the day with `DayReplayAsOf` (pure):
   - only candles that had closed by the moment;
   - only plans armed and trades sent by then;
   - a plan or trade still running loses its ending (status back to waiting, no close time, exit,
     result);
   - every plan's hypothetical result is removed;
   - only events up to the moment;
   - the note says "As of HH:MM".
   Without `asOf` the day is unchanged.
2. **Actual against hypothetical.** `GET /api/v1/reports/day-replay/compare?symbol&date` returns one
   row per plan: the replay's result to expiry after costs (hypothetical) next to the account's
   trade from that plan (actual). Actual R is measured from the plan's own stop, so a trailed stop
   does not change the yardstick, and it is before fees. The money result after fees is shown
   beside it. A plan without a trade, or a trade still open, has no actual R.
3. **Learning proposals (V46 `learning_proposal`).**
   - Each proposal holds a title, the change and the reason in the trader's words, plus the
     replay evidence: instrument, day, as-of moment, plan ids.
   - Private: every query is scoped to the signed-in account, and another account's proposal is
     "not found".
   - Versioned: a revision is a new row with the same key, and the one it replaced becomes
     `SUPERSEDED`. A database trigger refuses any edit of a version's words or evidence and any
     delete; only the status and the decision time move on.
   - The trader decides `ACCEPTED`, `REJECTED` or `WITHDRAWN`, once.
   - API: `/api/v1/learning-proposals` (list, `POST` new, `GET /{key}` history,
     `POST /{key}/versions`, `POST /{key}/decision`).
4. **No automatic adoption.** Accepting records the decision only. Nothing reads proposals except
   their own service and controller: no setting, strategy, prompt or nightly review uses them.
   `LearningProposalIT` pins that only the controller depends on the service.

## Consequences
- A trader can step through a day and see exactly what was known at each moment, then compare
  what the plans would have done with what really happened.
- Ideas are kept with their evidence and a clear decision trail. Acting on one remains a manual
  change, which is itself recorded where it happens (settings, adoption record R14).

## Alternatives considered
- **Feed accepted proposals to the AI's prompt or the nightly review.** Rejected by the acceptance
  rule (no automatic adoption). It could be a later owner decision with its own ADR.
- **A separate as-of endpoint that queries the database as of the moment.** Rejected: the day is
  already assembled, and cutting it is pure and easy to test. Stored rows only gain later facts
  (endings), which the cut removes.
- **Edit proposals in place.** Rejected: versions keep what the trader thought at the time.
