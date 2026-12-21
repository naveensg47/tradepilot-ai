# Review of ChatGPT PRs #166–#233 (2026-12-21)

Independent review by Claude, as the work log's rule 4 requires, done after the merge because
these PRs went in unreviewed. Scope: every application change in #166–#233 (master 3e46c9b to
a4f8556), the SQL and Python study tools under `tools/`, and the joins and time boundaries that
ChatGPT's I/J/L readiness note asked Claude to check.

## Verdict

No live trading behaviour changed. Of about 68 PRs, only three touch the running trading path:
#228 (trade state and its audit event saved in one transaction, correct and an improvement),
#229 (restart drill test only) and #189 (the AI read reuses its rendered prompt for the fallback
model inside one judgment, plus one `AI_READ_V1` log line with no prompt text). Everything else is
research, evidence collection or UI. ChatGPT's own verdict, HOLD for promotion because the evidence
is too thin, still stands.

Two real defects and three smaller issues were found. All five are fixed in this PR.

## Fixed in this PR

| # | Severity | Finding | Fix |
| --- | --- | --- | --- |
| 1 | Medium | `tools/forward-review/latency.sql` had no upper time bound on checks, fills or closes. A past window counted checks made after `until`, so a review of last week was coloured by this week. The in-app version of the same query was bounded. | Bounded checks, fills and closes at `until`. The fixture now has a check after the window. The old SQL counts it and the new SQL does not. |
| 2 | Medium | The forward evidence collector and its report endpoint had Gold and Bitcoin written into the code, while every other feature reads its markets from settings. `ForwardModel.costs` scored any symbol other than XAUTUSD with Bitcoin's fees, so a new market would have been either skipped silently or scored with the wrong costs. | `tradepilot.forward.symbols` and `tradepilot.forward.enabled`. One cost profile per market. A market without a profile is refused by the collector (one warning) and the endpoint (400), so live data never borrows another market's fees. ADR-0102 amendment 1. |
| 3 | Low–medium | The market radar (#166) downloaded candles from Delta inside `ConcurrentHashMap.compute`. That holds a map lock for the whole download, so one market's slow answer can block another market's radar request, which goes against the JDK's contract for `compute`. | A per-market lock outside the map: one download per market at a time, and other markets are never blocked. |
| 4 | Low | ADRs 0092–0108 were missing from `docs/adr/README.md`. | Index rows added. |
| 5 | Low | New runtime classes had little or no Javadoc, against the project's comment-every-function rule. | Javadoc added to the forward ledger (collector, model, settings, shadow selection, report service), the report endpoint, `HourRange`, `ShadowEntryWindow`, `JudgeTrace` and `MarketFeatures`. |

`docs/work-log.md` is also tidied. It was out of order and still showed #233 and #234 as open.
It now has Rules, Next free, In progress, a Done table that includes #190–#234, and the original
evidence notes kept word for word.

## Checked and found correct

* **Forward ledger joins.** `forward_evidence.entry_at` is two bars after the decision candle
  opened, and every join uses `candle_open_time = entry_at - 10 minutes`. `analysis_run` is unique
  per (symbol, timeframe, candle) (V5), so none of these joins can fan out and inflate counts.
* **Owner scoping.** Every account figure in `ForwardReports` (paper filter, timing, paths,
  account) filters `pre_trade_check.user_id` by the signed-in user, and trades are joined on the
  same user. The shared ledger holds no user ids.
* **No look-ahead in the app.** A prediction can only be inserted while the clock is before its
  entry (SQL guard plus `CHECK` constraint). It is resolved only once the full hour has passed. The
  shadow ranking reads only rows resolved before the capture moment, from the previous 30 days.
* **Study SQL.** `gates.sql`, `call-audit.sql`, `fire-window.sql`, `replacements.sql` and
  `paper-evidence/compare.sql` bound their windows and censor plans that end after `until`.
* **#228.** `updateWithEvent` is `@Transactional` on the JDBC repository and is used for every
  reconciler state change, so a crash can no longer leave a state change without its event.

## Not fixed: for Naveen to decide or for a follow-up

1. **The ledger measures a later entry than the live autopilot.** The forward evidence enters at
   the open two bars after the decision candle opened. The autopilot can enter up to five minutes
   sooner. The comparisons are still fair to each other, but their points are not the points the
   live system would get. This is documented in ADR-0102 amendment 1 and left unchanged so that
   version 1 rows stay comparable.
2. **UI wording.** The new Evidence, Forward and Shadow screens use research language ("cohorts",
   "Mean per pair · Δ changes vs Technical · DD cumulative point drawdown", "1.5× costs"), which
   goes against the plain-language rule. A wording pass is suggested.
3. **Frontend market lists.** `lib/paired.ts`, `StrategyComparison.tsx` and `ReviewPage.tsx` list
   Gold and Bitcoin in code. This is harmless today. It should read from the backend when a third
   market is added.
4. **Research-only classes** (`AiStudy`, `ForwardAudit`, `RollingReview`, `ShadowReview`,
   `PairedReplay`, `RetestStudy`, `ShadowRetest`, `ForwardReport` records) still have sparse
   Javadoc.
5. **Process.** #166–#233 merged with no review. Rule 4 in the work log (Claude reviews ChatGPT
   PRs before merge) should be followed again, especially for anything touching `execution`,
   `reconciliation`, `risk` or `analysis/judge`.

## Tests run for this PR

* Backend: full `./gradlew build` passed: 1,160 tests, 0 failures, 64 skipped (Docker ITs, which
  run in CI), plus `spotlessCheck`.
* `tools/forward-review/test.sh` passed against PostgreSQL 16. The same fixture with the old SQL
  fails, showing the leaked row.
* Frontend: no frontend files changed.
