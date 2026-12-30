# I1–I6 · Execution evidence

[ADR 0187](../../docs/adr/0187-execution-evidence.md) covers passive capture. Nothing in this directory places an order, contacts an exchange or calls an AI model. It does not evaluate the sealed strategy studies.

## Private operation

Use an authorized local read-only PostgreSQL connection and the designated TRADEPILOT_TRADING_EXCHANGE_OWNER_ID. START and CUTOFF are UTC Unix seconds, inclusive then exclusive. Use completed historical periods. Do not publish the SQL stream, connection details or results. The stream has individual prices and times. Only pipe it to the local summarizer.

```sh
set -o pipefail
psql -XqAt -v ON_ERROR_STOP=1 -v start="$START" -v cutoff="$CUTOFF" -f lifecycle.sql | python3 -B lifecycle.py
```

The report selects the owner's TESTNET orders by creation time, separately for BTCUSD and XAUTUSD. It uses a repeatable read and the current ledger. Orders or management rows updated at or beyond cutoff are counted separately and excluded because their earlier state cannot be inferred. A trade spanning cutoff may therefore be absent from durations. The [H review](../../docs/validation/section-h/README.md) uses an opening-time cohort. Neither cohort is an as-of ledger reconstruction.

Each measured quantity has its own sample size, mean, median and nearest-rank 90th percentile. Durations are seconds. Prices and costs are points per unit, never added across markets. Absent measurements have no sample. Absent counters mean no recorded instances. Review coverage before reading any average.

## I1 and I2 · Quote quality and transaction costs

Before V85 and before application deployment there is no historical quote reconstruction. The five-second guard, worker saturation, missing exchange timestamps, unpaired quotes and disconnects can all leave gaps after deployment. Quote age uses the source timestamp. A limit entry can rest for much longer than this guard. The reference is the local observation at submission. The first fill observation and closure quotes are reported separately and never used as earlier benchmarks.

For a buy use ask as the touch and for a sell use bid. The closing side reverses the entry direction. Positive means adverse.

- Half-spread = (ask − bid) / 2.
- Beyond touch = direction × (recorded price − touch). This includes market movement while an order rests, price improvement and other execution effects. It cannot identify their causes.
- Shortfall from midpoint = half-spread + beyond touch. Never add spread again to that total or deduct these diagnostics from ledger P&L.
- Recorded entry versus plan uses the venue plan, already shifted. A reconciler can substitute planned price when the average is missing. Exclude exact-plan non-immediate entries from quote-based shortfall conservatively. They remain in recorded comparisons.
- Exit shortfall requires a single recorded managed exit request, matching management reason, no refusal or retry, no recorded partial and a reconciled close. The reference describes the requested exit. It does not prove which order matched on the venue. Bracket exits and mixed exits have no reliable submission reference.
- Costs use recorded round-trip fees divided by filled units. No guessed split by leg. Provisional, estimated, missing and inconsistent closures are excluded. A reconciled value validates arithmetic only. The private ledger cannot independently establish exchange fees that were never reported.

## I3 · Order lifecycle

Separate decision to send, send to acknowledgement, send to first fill observation, resting acknowledgement to first observed fill, creation to managed open and unfilled expiry or cancellation. An immediate filled acceptance and the first partial fill are distinct from a resting order's final opening. Flag first observations over 60 seconds as a diagnostic bucket only. Compare first observation and send independently to recorded expiry. A delayed observation is not proof of a late exchange fill. An expired entry is not evidence that a profitable opportunity was missed.

## I4 · Retention

Reuse E3's best complete five-minute close with shifted fill, taker costs, modeled market friction and signed funding. Exclude partial reductions, missing management, missing alignment, incomplete history and trades with no full interior close. A target message alone does not prove a reduction. For positive peaks, compare with recorded net points less modeled funding to closure. Clamp retained points between zero and the observed peak. Report the remainder as surrendered and count exits above peak and nonpositive finishes separately. Five-minute closes omit intrabar highs, and real-market basis can drift. This selected subset cannot establish that an earlier exit would improve performance.

## I5 and I6 · Checks

Check approval linkage, recorded risk versus authorization, signal side and shifted entry, stop and final target. Separate unavailable geometry. Count corrections, mismatch events, invalid quantities, missing events and clock inversions. Reconcile signed price difference times filled units less fees to stored net within 0.0001. Reuse H's operations.sql for veto combinations, partial notes and stop changes. No thresholds or trading policy change.

Run locally from this directory with PostgreSQL tools on PATH.

```sh
python3 -B -m unittest discover
./test-capture.sh
./test-lifecycle.sh
```

Both shell fixtures use temporary socket-only clusters. The first runs V85 and the actual recorder insert with synthetic parameters. The second exercises the SQL-to-Python pipeline before and after V85 with explicit account, cutoff and venue controls. The private historical run used the pre-V85 path. Future coverage must be checked after deployment. No account outputs are committed.
