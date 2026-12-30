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
