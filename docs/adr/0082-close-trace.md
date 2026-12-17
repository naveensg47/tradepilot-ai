# ADR-0082: Close trace (what became of every candle close)

**Status:** Accepted (2026-12-17; roadmap item R11, scoped from the requirement document's short
description because the Phase 6 file it cites is not available)

## Context
R11, "Missed-opportunity attribution": record per-close stages, reason codes and latency without
changing cadence, so that no setup, abstention, expiry, veto, failure and fill can each be traced
on their own. The opportunity funnel (ADR-0063) counts these outcomes over a period, but cannot
say what happened to one particular close. A trader who asks "why no trade at 10:15?" has to read
several screens: the decision, its ready trades, the safety check and the order.

## Decision
1. **Read-only, assembled from what is already stored.** `analysis_run` (the read, its skip
   reason, its AI time), `ready_trade` (ideas the read armed and how each ended),
   `pre_trade_check` (the account's check and veto codes) and `trade` (the order and its fill)
   already hold every stage with a time. No new table, no migration, no new write in the trading
   path, so the autopilot's cadence and behaviour cannot change.
2. **One trace per close, one path per route out of it.** The close's own read is one path; each
   trade-map idea it armed is another. Every path ends in exactly one stage:
   `NOT_READ` (market closed or quiet, too little history, chaotic, no code setup, big picture
   against, playbook stands aside, instrument unavailable, late close), `PASSED` (the AI or the
   plan rules passed), `READ_FAILED` (no AI answer), `WAITING`, `EXPIRED`, `REPLACED` (a newer
   read, or stopped out first), `NOT_CHECKED` (a signal with no check recorded), `PAPER`,
   `VETOED` (with the veto codes), `SEND_FAILED`, `SENT`, `NOT_FILLED`, `FILLED`.
3. **Latency.** Each trace carries seconds from the candle close to the stored read and the AI's
   own time; each path carries seconds from the close to where it ended (check, send or fill).
4. **Per account.** Reads and ideas are shared; checks and orders are the signed-in account's
   only. A fired idea's decision is followed under its idea, not listed as a close of its own.
   Re-entries (ADR-0060) come from a stopped trade, not a close, and are left out.
5. **API.** `GET /api/v1/reports/close-trace?symbol=&hours=24`: hours 1 to 72, at most 300
   closes, newest first. `CloseTraceAssembler` is a pure function so each stage is unit tested;
   `JdbcCloseTraceSource` is tested against PostgreSQL.

## Alternatives considered
- **A trace table written at each stage.** Exact, but adds writes on the trading path for data
  that already exists, and a migration. Rejected for now; it can come if a stage turns out not to
  be stored.
- **Extend the funnel (ADR-0063).** The funnel answers "how many"; this answers "which one and
  why". Both stay.

## Consequences
- Every "no trade" now has one named reason per close; the Reports page can list them.
- A stage that is not stored today (for example an order refused before it was saved) shows as
  `NOT_CHECKED` with "Allowed, no order recorded", which is honest but not specific.
- Read-only: rollback is reverting the code; no data to undo.
