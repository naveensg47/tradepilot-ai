# Offline attribution

Use a read-only PostgreSQL connection to a trusted TradePilot snapshot. Run psql with -X, ON_ERROR_STOP=1, since and until as UTC timestamps and account as the authorized account UUID. Pass values with -v and run each file with -f. Keep account details, raw history and results out of Git.

- gates.sql follows source decisions into direct signals and original plans, then into fired analysis, account checks and recorded entries. Counts are paths. Multiple plans per source are possible. Latency percentiles are path weighted. Absence of a recorded entry before cutoff is unresolved.
- reads.sql removes fired derivatives and counts nearby model records with the same prompt version, timeframe, model and symbol. The diagnostic six-minute interval captures adjacent five-minute reads. Matching skip codes do not establish identical prompts or wasted inference.
- replacements.sql compares actual cancellation with continued level observation on the same stored minutes. Requires expiry inside the study boundary, excludes the partial cancellation minute, separates historical policy versions and suppresses missing windows. A level observed on OHLC data does not establish tick sequence, fill or profit. This is an exploratory retrospective using stored plan endings.
- Run sh tools/decision-study/test-gates.sh with PostgreSQL tools on PATH for an isolated fixture. It creates a disposable cluster on a private socket with no TCP listener and cleans up its own temporary directory.

Source decisions and original plans are shared market evidence. Account joins are scoped. A current account can have history across modes. Use mode-specific provenance for performance reporting. See ADR-0091 for uncovered decision gates.

See [recorded verdict pairs](judgment-pairs.md) for a five-minute sweep comparison with a common post-decision entry.

See [entry evidence](entry-evidence.md) for signed move consumption, gate outcomes on real candles, cost and trend comparisons, and advance notice of existing plans.

Section C starts with [the rejection audit](C1.md). It separates waiting instructions from explicit refusals before studying structure and costs.

Continue with [C2 recorded market structure](C2.md) and [C3 entry costs](C3.md). Run these diagnostics locally. All three use only the fixed historical period.

Section D starts with [stored AI level calls](D4.md) and then [the paired rejection study](D1-D5.md). D2 is descriptive and D3 was not triggered.

See [accepted trades](E-accepted.md) for private TESTNET diagnostics of losses, pre-entry invalidation and conviction.

[Management paths](E-management.md) uses the same input and separates recorded target events, estimated net marks and paired exit comparisons.

Section F starts with [private risk diagnostics](F-risk.md), using the owner-scoped testnet snapshot.

[F4–F6 paired exit timing and locked forward comparison](F-retention.md)

### Private matched entry comparison

Use [E's local owner prerequisites](E-accepted.md) and the historical snapshot only. Keep stdout local and out of CI. See [ADR 0183](../../docs/adr/0183-matched-entry.md) for assumptions and interpretation.

```sh
set -o pipefail
psql -XqAt -v ON_ERROR_STOP=1 -f accepted.sql | python3 -B matched_entry.py
```

### Private direction comparison

Use the same owner environment as the matched entry report. Run locally only and keep stdout private.

```sh
set -o pipefail
psql -XqAt -v ON_ERROR_STOP=1 -f accepted.sql | python3 -B paired_direction.py
```

[ADR 0184](../../docs/adr/0184-paired-direction.md) fixes the first five-minute open at or after each fill. Each market reports mean net points per unit after modeled execution friction, fees and funding. The reference range describes random direction portfolios. It is not a confidence interval on skill. Fallback counts sum across both arms. No output file is created.
