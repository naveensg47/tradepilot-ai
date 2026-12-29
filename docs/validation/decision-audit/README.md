# Decision audit verification

Base master `81500e4abe6d0481d84e3d9d6b616417a2d8ce45` (#314).

From backend, run `./gradlew test spotlessCheck --continue`. Inspect RecoveryReplayTest for break timing, execution assumptions and incomplete evidence, DecisionAuditControllerTest for the authenticated contract, ForwardEvidenceIT for replay and PerformanceByGroupIT for trade scope. These tests use fixtures.

For private reproduction, call DecisionAudit.report in a read-only repeatable-read transaction with the local owner, TESTNET, seven India calendar days, one instrument at a time and a clock fixed at 2026-12-29T16:30:00Z. Group trials by PLAN_ prefix and state. Average only non-null net and stressed points against zero for a skipped entry. An empty group has no estimate. Reproduction requires the same database history and settings.

This check ran locally with rollback. Results did not support promotion. No private account rows or credentials are included. Historical replay cannot validate future returns, broker fills or continuous uptime.

Gradle test and spotlessCheck succeeded on the feature branch. JUnit XML recorded 1,846 tests in 343 suites with no failures, errors or skips.

## Claude review follow-up

API (114), backtest (238) and focused application integration tests (7 across ForwardEvidenceIT and PerformanceByGroupIT) passed with spotlessCheck. The fixture includes a faster strategy row offset by one millisecond. The synthetic unknown market now expects unconfirmed scheduling. A local rollback replay of the same time window returned unchanged trial counts and point averages. For that trial-only reproduction the offline harness treated absent slots as unscheduled. Schedule boundaries were checked separately in tests.
