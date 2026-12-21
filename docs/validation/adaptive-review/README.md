# P–T operational review

## Decision efficiency and preparation

Concurrent manual analysis for the same symbol shares work within one service instance. This does not suppress scheduled analysis, enforce a cross-instance lock or change the 60-second answer cache. Investigate timed adjacent five-minute skips in AI Insights against actual market changes before deciding that a call was avoidable. A recorded delay spans candle close through the decision. It cannot isolate model time from scheduler delays.

Waiting plans use live quotes for an optional entry sensitivity. A negative approach speed means movement away from the level. Treat spread displacement as an additional stress beyond configured costs. Do not substitute these estimates for the watcher, admission checks, position sizing or stop management.

## Adaptive review

In the forward report, open **Regime replay**. Check the selected instrument, observation dates, configured pair and change floors, costs and target. Candidate counts include pending observations, while scoring requires resolved pairs. A candidate's first recorded reason can mask a second limitation such as insufficient history. No candidate is re-ranked.

The baseline is ADR 0108's frozen choice. For each regime and chosen route, use the earlier period's directional fills. Skip that route in the later period only if the count reaches the configured change minimum and total points are negative under both cost assumptions. Unseen groups keep the original choice. The usual one-hour separation is extended by one five-minute slot. Exclude training outcomes unresolved at the earliest possible later capture. A late outcome leaves a coverage flag.

Compare the original and filtered results on identical later observations, assigning zero to skips. Repeat on the hourly grid anchored at the split. For paper, compare only matching immediate signals allowed for the signed-in account and activated in their original slot. Order by close time and signal ID for drawdown. Both arms use the same denominator. Delayed recovery stays in the simulated comparison only. These checks do not estimate account equity, trade capacity or actual fills for missed entries.

## Release decision

1. Keep HOLD for stale capture, incomplete resolution, changed assumptions, inadequate samples, failed return or drawdown checks, or missing private evidence. Confirm the collector revision and settings externally. The ledger cannot prove unchanged deployment configuration.
2. Verify that closed paper outcomes reconcile with the private journal and that pending orders and exposure have been checked independently. Never infer flat exchange exposure from this report.
3. A clean rolling screen is exploratory. The existing sealed selector study evaluates the frozen baseline only. An adaptive change would require its own preregistered forward study, independent review and explicit owner approval. Do not use a baseline seal to approve an adaptive rule.
4. No runtime policy switch is shipped. Roll back the reporting change by reverting its application revision while retaining the evidence ledger. Any future trading rollout must specify its own previous policy revision, settings snapshot and rollback criteria.

## Regression

Run frontend `npm run check`, the signal, backtest and API Gradle tests, and `:app:test --tests '*ForwardEvidenceIT'` with disposable TimescaleDB. Verify integration tests actually ran because the fixture skips without Docker. Test declined rechecks, embargo boundaries, sparse histories, private account isolation and no-data display. Never point this fixture at an operator database.

## Executed checks on master 52bfba7 plus the proposed changes

The standalone S–T branch passed 174 backtest, 71 API and four ForwardEvidenceIT tests with Spotless. One frontend run timed out on two navigation checks under concurrent load. An unchanged rerun passed 377 tests, lint, formatting and build.

A separate temporary tree combined the selection attribution, sealed evaluator, decision preparation and adaptive review changes. It passed 257 signal, 176 backtest, 71 API and four TimescaleDB integration tests with zero skipped. The frontend passed 381 tests and a production build. The study passed eleven Python tests and the disposable PostgreSQL fixture. These are software checks. They do not establish profitable performance.

After the provider diagnostics update in #248, the combined code from #246 (da9a2a6), #247 (5c08668), #248 (8b8d68a) and #249 (d4863c2) passed 60 analysis, 257 signal, 176 backtest, 71 API and four TimescaleDB integration tests. Frontend check passed 382 tests, formatting, lint and build. Eleven offline tests and the disposable PostgreSQL fixture passed. The combined source tree was temporary. No branch was merged into master.
