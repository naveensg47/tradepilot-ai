# P · Waiting-plan conversion and entry quality

[ADR 0191](../../docs/adr/0191-plan-conversion.md) was registered at aacbba36. This follows O’s source-read timing study through the recorded lifecycle. It does not rerun the replacement challenger or change any gate.

Configure libpq for an authorized local read-only snapshot. Export TRADEPILOT_TRADING_EXCHANGE_OWNER_ID for the designated account. Run from the repository root in a private terminal with Python 3.10+ and psql. Keep both the raw pipe and aggregates private.

```bash
set -eo pipefail
: "${TRADEPILOT_TRADING_EXCHANGE_OWNER_ID:?export the designated owner UUID}"
psql -XqAt -v ON_ERROR_STOP=1 -f tools/decision-study/plan_conversion.sql |
  python3 -B tools/decision-study/plan_conversion.py
```

For synthetic verification run tools/decision-study/test-plan.sh with local PostgreSQL server tools and run python3 -B -m unittest test_plan_conversion from tools/decision-study.

## Denominators and limits

* Proposing reads count original AI decisions carrying a nonempty readyTrades array. Armed reads count those with at least one original plan in the window. Plan rows use their own creation times. A read can produce multiple plans, and source reads may predate the window. Do not divide plan rows by reads for an acceptance rate.
* Armed plans exclude retries and unverified sources. State counts reconcile to armed. The fired exit categories partition trigger claims. Signals, allowed checks, TESTNET orders and fills are cumulative stages. Veto combinations count once per check. A missing owner check or TESTNET order does not identify its cause. Fills include partial quantities. Post-cutoff updates are withheld.
* Trigger distance and the closest remaining gap are in arming ATR units. Only complete minute paths qualify. Trigger crossing uses the arming price, not trade direction. The stop applies only from its safe side at arming. After an actual stop, only a return to the trigger is checked. A minute crossing both active levels is ambiguous. First and last partial minutes are unobserved.
* For timeouts, read the transition table before considering a longer wait. A prior no-touch followed by a touch is a timing candidate only. A bar crossing while still armed can reflect a different price feed or missing observations. The end of the first crossing minute to the recorded claim is a bar-based discrepancy, not measured infrastructure latency.
* A missing review record does not prove a check was bypassed. Review duration, claim to decision timestamp and order to open are different clocks. The decision can be timestamped before the review. Never sum these medians.
* Entry metrics require a recorded testnet shift. Positive displacement means a worse fill on either side. Remaining room uses the original first target with an assumed market exit, spread and tick loss at exit and taxed taker fees on both legs. It does not estimate eventual profit, fill probability or funding. No outcome-based filter or trading recommendation is produced.
