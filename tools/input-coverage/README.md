# L · Private research input coverage

Use Python 3.10+ and psql configured for the intended local research database. Run from the repository root. Keep output local.

```sh
python3 -B tools/input-coverage/audit.py
(cd tools/input-coverage && python3 -B -m unittest discover && ./test-db.sh)
```

The second command requires PostgreSQL server tools for a disposable socket-only fixture. The audit uses a single read-only snapshot. It reads only the database clock and completed research timestamps from the source used in B2/B5 and K. No price or funding values, study verdicts, account data or exchange requests. No scheduled job or database writes.

* **B** covers the registered 58-day warm-up and final period. Missing slots are five minutes each. The longest run and first missing timestamp help locate interruptions. A missing start or last bar independently blocks final evaluation.
* **Hours missing inputs** counts completed hourly windows with missing dependencies using the original B2 and B5 lookbacks on strictly increasing artificial bars. The access wrapper returns no simulation arms. **Projected missing hours** fills every unfinished and future slot synthetically while leaving all elapsed gaps untouched. It estimates which rules would exceed the full-window allowance without repairs. A single missing daily close can affect weeks. Real ties, malformed values and flat paths can change exclusions. This is a diagnostic only.
* **Funding** checks every potential eight-hour boundary with the original sixteen-hour lookback. K includes the settlement buffer and a day of rate history. Uncovered boundaries need investigation but may have no trades. Missing hourly rates can coexist with covered settlements.
* **Locked** uses database UTC and the original study dates. Zero completed hours or settlements gives no evidence of completeness. Never use this command to unlock a study or infer performance.

For gaps, verify the database and source first. Restore missing history through the existing authorized research import process, then rerun this command. Check interior gaps separately since an incremental refresh may only append newer bars. Do not fill the store with artificial values, move cutoffs or inspect prospective outcomes.

## M · Restore missing closed research history

From the repository root, point libpq at the intended local research database. Use a role with read access to public.research_candle. Applying a repair also needs temporary table and insert privileges. Keep diagnostics local.

```sh
python3 -B tools/input-coverage/refresh.py
python3 -B tools/input-coverage/refresh.py --apply
python3 -B tools/input-coverage/audit.py
```

The first command checks for gaps without contacting Delta. Exit 0 means all elapsed slots are present at the expected source, 2 means gaps remain. Check the database and source before using the second command. The last command independently checks B and K dependencies. For ongoing freshness, repeat the check before research runs. No background job is installed.

The repair checks BTCUSD and XAUTUSD five-minute and hourly prices plus hourly funding from the start of B’s warm-up to the last closed slot at the earlier of database and host time. It follows DeltaHistoricalCandleSource’s unsigned endpoint and mapping. Unlike a range extension, this also detects interior gaps. It retries residual gaps with overlapping pages and never fabricates a missing candle. A missing volume maps to zero as in DeltaMapper.

Only missing timestamps are staged. One transaction inserts with conflict protection. Existing values and foreign-source rows are preserved. Foreign-source conflicts remain visible as gaps. A source outage or invalid response can abort a run. Empty or incomplete pages may leave residual gaps. Recheck after upstream publication. Coverage verifies timestamps, not the accuracy of previously stored values.

Run the offline tests above and tools/input-coverage/test-refresh.sh for a disposable insert-only PostgreSQL check. No application startup, exchange credentials, orders, model calls or changes to registered evaluations are required.
