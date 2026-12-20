# N1–N7 · Shadow selection review

Base e933d3852c2aead65eea65ae5093b41c648c9a14. Apply [#230](https://github.com/naveensg47/tradepilot-ai/pull/230) and V61 before evaluating new forecasts. Older servers omit shadow data. Existing observations remain unranked. No settings change, model request or order is required to view the results.

## Walkthrough for independent review

1. Open Review → Decisions, select BTCUSD or XAUTUSD and expand the forward report. Verify HOLD, coverage and prior counts. The seven-day view has at most 83 hourly observations per period. Use 14 or 30 days for the default 100-pair requirement.
2. Inspect ranked candidates and cost headroom. An absent verdict differs from a refusal. An explicit decline on a sweep can trigger only a bounded shadow recheck. A watch never enters. The queue is a snapshot and resolution is retrospective.
3. Compare sweep with ranked points on identical entry windows. Check hourly subsets, stressed totals and drawdowns. Confirm gaps prevent progression. Passing requests further study only.
4. Compare retained paper signals with the signed-in account's closed baseline. Skipped opportunities count as zero within the filter. Delayed and unobserved fills have no measured paper performance.
5. Preview the generated recommendation, save it explicitly and inspect the private proposal history. Acceptance only changes the proposal record. Verify another account cannot see it. No proposal was saved on any real account during validation.

## Evidence and limits

- Backend offline build succeeded after fixing a synthetic fixture missing range fields. Gradle reused unchanged tasks. XML totals 1,144 tests, zero failures, errors or skips. Includes PostgreSQL migration, cutoff, isolation and restart coverage. Default restart drill completed 776 passes in one second with simulated gateway. See the separate N7 runbook for the longer stress test.
- Frontend npm run check succeeded including formatting, lint, 347 tests, TypeScript and Vite. One concurrent run timed out waiting for the Review instrument control. The unchanged full suite and a separate targeted rerun passed. No browser or production acceptance claim.
- Local read-only seven-day aggregates on 2026-12-20 showed 90 captures and 77 resolved per symbol, zero gap-free AI pairs and zero allowed paper activations. These predate deployment. No v1 performance conclusion is possible. Forward paper validation, a sealed holdout and a sustained paper-market soak remain open.
