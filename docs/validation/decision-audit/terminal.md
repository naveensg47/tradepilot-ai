# Insights decision history

Base master `81500e4abe6d0481d84e3d9d6b616417a2d8ce45`. Deploy the ADR 0174 report before this view.

From frontend run `npm run format:check`, `npm run lint`, `npm test -- --maxWorkers=1` and `npm run build`. The component tests use synthetic data.

## Manual acceptance checks for review

1. Expand the audit in Insights. Switch market, account and India calendar period. Confirm stale private rows disappear on a change.
2. Compare a missing bar with a late read. A scheduled model pause alone should not indicate missing engine decisions.
3. Inspect direct skips and blocked plans separately. Match chart timestamps to the decision and distinguish unscored trials from losses.
4. Open a trade from the results table. Compare drift and complete-bar movement with the trade page. Check that fees are not deducted twice.
5. Confirm an unavailable report offers a retry and leaves other Insights views usable.

## Automated results

Format and lint passed. Four App tests timed out during concurrent Gradle work. The single-worker run passed all 609 tests in 121 files and the production build passed. Browser acceptance checks remain pending.

## Claude review follow-up

610 frontend tests passed with two workers, along with formatting, lint and production build. Tests cover configured market choices, an excluded five-minute slot, the Bitcoin target explanation and the seven-day refresh control. A full week still transfers all candle paths on request. Periodic, focus and reconnect refreshes are disabled for that window. Today retains minute updates.
