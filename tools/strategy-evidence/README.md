# Private strategy evidence

ADR 0188 fixes the historical interval and the one challenger. Use JDK 21, Python 3.10+ and PostgreSQL client tools. Run from the repository root. Local PostgreSQL server tools are also needed for the isolated synthetic checks.

```sh
(cd backend && ./gradlew --offline :modules:risk:classes)
tools/strategy-evidence/test-records.sh
tools/strategy-evidence/test-pipeline.sh
(cd tools/strategy-evidence && python3 -B -m unittest discover)
```

For a private replay, use an authorized read-only local database connection via libpq and set TRADEPILOT_TRADING_EXCHANGE_OWNER_ID to the designated UUID. Use a private terminal with logging disabled. Never publish the pipe, output or error logs. No application, model or exchange connection is needed.

```bash
set -eo pipefail
: "${TRADEPILOT_TRADING_EXCHANGE_OWNER_ID:?export the owner UUID first}"
psql -XqAt -v ON_ERROR_STOP=1 -f tools/strategy-evidence/strategy.sql |
  python3 -B tools/strategy-evidence/study.py
```

Each market ends with totals and a sizing comparison. Group rows separate direct calls, triggered plans, linked reentries, adopted strategies, independent rules and uncertain provenance. Adoption labels are local to the report. Unknown styles cannot qualify for strategy sizing. Exclusions count the first failed check. Later updates have no reconstructed historical state. Duplicate joins abort the report.

R is the recorded initial monetary risk per trade. Net subtracts modeled funding from fee-inclusive ledger P&L. Funding assumes the initial filled size through close, so partial exits can distort carry. Inspect fallback settlements. Downside sums negative outcomes. Best-day sensitivity removes the largest UTC check-day contribution.

The Java helper applies the default results rule to prior ledger R. Both policies start cold and weight the same completed outcomes. Totals simulate proportional exposure without contract rounding, account overlays or compounding. They do not reconstruct actual account settings. The random tail measures how often shuffled challenger weights within style match or exceed the challenger total. The paired test flips whole days of differences. Both are omitted when shares never change. Treat the two markets separately and both tests as exploratory. Sparse differences cannot establish equivalence. Do not promote a policy from this sample.

Do not run the sizing comparison on the December interval for an answer. It holds too few trades to change 30 sizes, so it can only say `insufficient` (see the review note in ADR 0188). The tool is kept for a later interval, registered before its results are seen.

## Section K · Prospective assessment

[ADR 0189](../../docs/adr/0189-forward-sizing.md) registers a separate January–June 2027 cohort. Use a clean checkout of the reviewed K revision and compile its Java classes as above to preserve the default sizing rule. Do not use the December SQL pipe for K.

On or after **8 July 2027 UTC**, verify the local read-only connection, designated account environment and snapshot completeness before running once from the repository root.

```sh
python3 -B tools/strategy-evidence/forward.py
```

Before that date the command returns HOLD without connecting. PostgreSQL checks its own clock too. A seven-day settlement allowance never adds July entries. The report does not schedule jobs or call an AI or exchange.

Only aggregate results go to ~/.tradepilot/adr-0189.json with owner-only permissions. An empty or insufficient study also consumes the local evaluation. Keep the receipt private. A second invocation will not overwrite it. A concurrent invocation or interrupted process may leave a .pending file. Check for an active process and preserve any completed evidence before investigating. Local protection does not coordinate machines.

Read each market independently. The holds list identifies unmet coverage, cost, concentration or comparison tests. Review is blocked for a market when more than 5% of its closed records are excluded or lack funding rates. A hold can also mean the difference is too small to see in six months. INDEPENDENT_REVIEW cannot authorize trading changes. No threshold or date adjustment after inspecting results.
