# Sprint 01.1 validation evidence

**Hold exchange-enabled rollout.** The baseline and expanded suites passed. Five separate safety probes failed. A passing concurrency test also reproduced approvals exceeding the shared risk cap before fills became visible. No exchange orders were submitted.

| Reference | Revision |
| --- | --- |
| Tested master, 16 December 2026 | [9cee086d5c15ca171ae5954536c9e42b708fe34e](https://github.com/naveensg47/tradepilot-ai/commit/9cee086d5c15ca171ae5954536c9e42b708fe34e) |
| Archived test source from [PR #113](https://github.com/naveensg47/tradepilot-ai/pull/113) | [2df2175c36240e1a04b531f211f781533418efa2](https://github.com/naveensg47/tradepilot-ai/tree/2df2175c36240e1a04b531f211f781533418efa2) |

These artifacts document the original local runs. The second revision identifies the published snapshot of the expanded tests. This documentation branch adds no tests to the executable suite.

## Review path

1. Read the [validation report](report.md) for environment details, the V36 to V41 migration, seven integrated scenarios and coverage limits.
2. Review the [findings](findings.md) alongside [diagnostic outcomes](results/diagnostics.csv). Two intermediate failures were corrected test assumptions. Five failing safety expectations remain outside the default suite. The [diagnostic appendix](probes.md) preserves their test diff and reproduction steps.
3. Inspect the [13 sanitized log extracts](logs/README.md) and [run totals](results/runs.csv). The baseline had 837 backend and 220 frontend passes. The expanded suite had 857 backend and 222 frontend passes. These runs overlap.
4. Independently sum the [backend suite results](results/backend-suites.csv) or inspect the [857 backend cases](results/backend-cases.csv). They include 44 app tests and 813 module tests. The 77 exchange adapter cases are included in the module count. The [final frontend log](logs/fe3.txt) records 48 files and 222 tests. Empty CSV fields mean the runner did not report a separate count.

The backend production image remains unverified because available storage fell below 1 GiB. Clean database initialization and the synthetic upgrade used isolated containers. No live database, credential values or raw application logs are included.

## Integrity

From this directory, run `shasum -a 256 -c SHA256SUMS` to verify the published files. The manifest covers everything here except itself. It verifies file contents, not the independent correctness of the tests.
