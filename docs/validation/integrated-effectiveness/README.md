# Integrated effectiveness review of #250–252

Master `983f0f517d20b45d0ce28680737694b917bd070b` includes #253–254. The observed window ends 2026-12-22 01:15 UTC. It spans multiple prompt versions and predates the companion corrections. No performance promotion is supported. No account identifiers, order data, raw prompts or provider responses are included.

| Question | Observation and decision |
| --- | --- |
| Style selection | Explicit scalp and intraday signals appeared. Only the scalp filled. Swing remains unobserved. Code and legacy signals without a stored style stay unassigned. |
| Provider recovery | After the last 400 the subsequent unavailable reads were budget blocks. Preserve the budget. Separate positive judgements from issued signals and fills. |
| Paper frequency and latency | No PAPER checks in the trailing day. Account timing is unknown. All-signal simulated activation is a separate population. |
| Net result | The scored simulations lost money in risk units before and after modeled friction. One inverted timestamp was excluded. |
| Missed entries | A positive BTC sweep had no code setup. A different positive sweep had an explicit decline. A repeated gate does not establish that it was unnecessary. |
| Setup risk | BTC unassigned break retests were positive gross and negative net. The sample is insufficient to rank styles. Keep the frozen selector in shadow. |

## Reproduction

Use an authorized read-only PostgreSQL connection with normal libpq configuration. Only run against a local research copy. Run from tools/forward-review. Unix seconds use inclusive starts and exclusive cutoffs for both SQL reports.

```sh
sh test.sh
psql -XqAtw -v ON_ERROR_STOP=1 -v start=1797815700 -v cutoff=1797902100 -f effectiveness.sql
psql -XqAtw -v ON_ERROR_STOP=1 -v start=1797862211 -v cutoff=1797902100 -f gates.sql
python3 -B - <<'PY'
import availability as a
for symbol in ('XAUTUSD','BTCUSD'):
    start, cutoff = 1797863100, 1797902100
    finish = cutoff - 3600
    rows = a.fetch(symbol, start, finish, cutoff)
    r = a.report(rows, start, finish)
    print(symbol, a.recovery(symbol, cutoff), r['coverage'], r['verdicts'])
    print(r['comparisons'], r['movement']['eitherDirectionCeiling'])
PY
```

The grid starts after both last rejections and allows an hour for maturity. Each instrument had 118 resolved five-minute windows. Judged pairs include explicit declines at zero. Missing verdicts stay outside that comparison. The frozen selector is compared with sweep on all eligible matched windows. Overlapping point returns are diagnostics, not a portfolio. The movement ceiling uses hindsight and cannot demonstrate executable entries.

The gate report separates fired plans and direct reads. A repeat is the same skip reason on successive direct decisions for the same symbol less than seven minutes apart. Use the existing account-scoped paper evidence tools for routing. Neither SQL report joins private account tables.

The simulation report groups issuance by symbol, stored style and setup pattern. It measures decision-to-activation seconds. Unfilled closures and running trades are separate. Invalid closed fills are unpriced. No scored rows means null returns. Gross R uses persisted results. Net R subtracts the ForwardModel flat funding, round-trip fills and tax-inclusive taker fees divided by initial price risk. Stress multiplies all friction by 1.5. Drawdown uses a zero starting high and close-time order with signal ID breaking ties. It is an equal-risk diagnostic. Actual fees, sizing and account equity can differ. Recheck constants when ForwardModel changes.

Fixtures cover cutoff censoring, funding boundaries, invalid timestamps, legacy separation, losses from the initial high, trigger separation and direct repeats. Rerun on fresh observations after rollout. Do not backfill style labels or rewrite prior outcomes.
