# N7 · Interrupted placement and recovery

Base 8a20080c0dee122c3d6ca9b22e1cf27c67468bfe. The integration test uses the application test configuration, a disposable TimescaleDB container, the production Flyway migrations and four separate Spring Boot JVMs. Child processes inherit no credentials. The test supplies the container connection and a synthetic owner, uses a loopback random web port, replaces the trading gateway with a mock and disables scheduled work. No exchange traffic is needed.

## Run

From backend with Docker available and cached dependencies and images, run

```sh
N7_SECONDS=120 ./gradlew --offline :app:test --tests '*RestartDrillIT' --rerun-tasks
```

The default regression run spends one second in the repeated reconciliation phase. N7_SECONDS accepts 1 through 86400. Use fresh results for each drill. Inspect the RestartDrillIT XML under app/build/test-results/test and the N7 cycles line in Gradle output. A skipped Docker test is **no evidence**. Run one Gradle test invocation per working tree at a time.

## Expected sequence

1. Persist a synthetic approved check and sized PLACING trade. Terminate only the fixture child with exit code 17 before acknowledgement. The order already exists in the simulated gateway. No submission call is made.
2. Attempt startup without the designated owner. The owner-check exception about live trades is expected. A successful boot in this phase fails the test.
3. Restart with the correct owner. Check readiness starts false. Reconcile the fill by client ID, reject duplicate insertion and verify one open trade and one FILLED event.
4. Restart again. Verify that the recovered trade needs no new placement lookup. Remove protection and verify new entries are blocked. Restore the stop, simulate an unreadable position and verify entry readiness fails closed again. Restore reads, repeat reconciliation and verify the persisted identity, size, entry, stop, risk and audit count. Check gateway calls against a read-only allowlist.

The expected error and warning messages are synthetic. A real mismatch requires the operator to verify the designated owner, positions, pending orders and protection independently. Do not bypass the owner check, delete the ledger or resend an uncertain placement.

## Scope

Timings measure one synchronous reconciliation pass with a local container and simulated gateway. The nearest-rank p95 histogram rounds up to milliseconds and saturates at 10000 ms. Repeated passes use the same position. This does not validate venue latency, broker delivery, a changing market, a scheduler soak, database failover, production credentials or profitability. A separate long-duration paper run under representative load is still required before deployment.

## Observed on 2026-12-20

The 120-second drill on the base above passed with one test executed, no skips and no failures. The bounded repeat phase completed 102,218 passes, p95 in the 3 ms bucket and maximum 134.823 ms. The whole Gradle invocation took 165 seconds. An earlier overlapping invocation lost its Gradle result file and is excluded. No credentials or private ledger rows are included.

Combined the backend files from #228 (5a4e898) and #229 (f60fa40) in an isolated working tree. Gradle offline checks for app, execution, reconciliation and risk passed in 128 seconds with 12 tasks executed and 48 up to date. XML totals were 68 app, 86 execution, 21 reconciliation and 110 risk tests, zero failures, errors or skips. The combined restart test used its default one-second phase and completed 452 passes. The earlier two-minute measurement excludes the transactional change.

The separate TradeFlowIT fault injection rejected the event detail after writing the trade. Without a transaction the persisted state was OPEN instead of PLACING. With #228 the state rolled back to PLACING and a valid retry succeeded. No repair of historical events was attempted.
