# O · Waiting plans and opportunity selection

[ADR 0190](../../docs/adr/0190-watch-selection.md) was registered at f3fd38b1. This adds one question to C1 and C2. Within the same market and eight-hour UTC session, does the AI propose a plan at a better time for a one-hour trend entry than when it explicitly declines? Both observations use the same trend direction. No order would necessarily have filled this way.

Use Python 3.10+ and local libpq configuration for a trusted read-only snapshot. Use a private terminal. From the repository root run

```sh
(cd tools/decision-study && python3 -B -m unittest test_watch_selection)
PGOPTIONS='-c default_transaction_read_only=on' python3 -B tools/decision-study/watch_selection.py
```

Only aggregate JSON reaches stdout. Keep it local. C1 reads and B history queries use separate read-only transactions. Use a stable database for replication. No credentials for a model or venue are needed. The input window is fixed. Earlier prices supply trailing features and no prospective outcomes enter the query.

## Reading the output

* Each market stands alone. Reads reconcile to exclusions, unmatched moments and twice the number of matched pairs. A missing path or funding fallback drops the whole pair. Scored plus dropped equals matched.
* Means are price points per hypothetical entry after costs. The stressed comparison doubles spread and tick losses and taker fees. Funding uses the rate available at settlement on the simulated fill. The best-day sensitivity is a total across remaining pairs.
* A pair belongs to its UTC decision day, even if the exit crosses midnight. The day test flips signs of whole daily differences. It is descriptive on exposed history. Small samples and dependence between days limit interpretation.
* An insufficient result cannot support changing selection. Even fresh_research_only requires a new independent sample. This comparison does not evaluate actual trade performance, plan direction, execution probability or a deployable filter. It cannot change model inputs, strategy settings or live trades.
