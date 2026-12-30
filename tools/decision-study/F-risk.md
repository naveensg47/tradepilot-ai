# F1–F3 · Private pre-entry diagnostics

Registered before inspection in [ADR 0182](../../docs/adr/0182-loss-retention.md), commit 19a8a3b8. Use [E's local prerequisites](E-accepted.md). The read-only snapshot now also includes the original signal entry. Neither quantity nor prices are sent elsewhere. Keep all output private.

```sh
set -o pipefail
psql -XqAt -v ON_ERROR_STOP=1 -f accepted.sql | python3 -B loss_risk.py
python3 -B -m unittest discover
```

F1 uses the planned entry, first target, stop and prior five-minute ATR. Standard modeled costs include tax and adverse stop slip. Eventual holding duration is unknown so this pre-entry flag cannot include future funding. Large loss labels use recorded net TESTNET points per unit. If every row has the same flag, the sample cannot show discrimination. Do not use this as an entry restriction. Before reading anything into the route of the large losses, compare it with the route of all trades. If most trades came from waiting plans, most large losses will too.

F2 measures the stop relative to the planned entry and last confirmed opposing swing, regardless of whether the actual exchange stop was later moved. An entry already past the swing has its own category. The stop multiple is the original distance divided by the 14-bar mean true range. For recorded stop exits, distinguish the initial signal price being touched within a fully held market bar, only on boundary bars, or nowhere in the available candles. Missing bars are unknown. A testnet stop can be triggered by a changing basis. Reconciliation time can lag the actual fill. No attribution to an exchange fault or a causal stop error is possible.

F3 measures age from arming through order creation. Freeze the last confirmed opposing swing at arming and compare with the existing original-stop invalidation diagnostic. A complete adverse close at or through the price counts as a breach. Report absent history, no confirmed swing and insufficient elapsed time separately from an intact thesis. Age alone never rejects a trade.

Historical measurement ran locally. 83 decision-study tests passed. The flag did not separate Bitcoin risks, and sparse or boundary-only observations limit any stop or expiry inference. The study makes no change to accepted strategies or management.
