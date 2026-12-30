# E1, E2 and E5 · Audit accepted AI trades

[ADR 0181](../../docs/adr/0181-accepted-trades.md) was registered at 9d934886. The fixed period is 11–29 December 2026 UTC. Run locally from this directory with Python 3.10+, psql and a read-only libpq connection to the local database. Supply TRADEPILOT_TRADING_EXCHANGE_OWNER_ID through the existing private environment. Keep the pipe, output and account details private.

```sh
set -o pipefail
psql -XqAt -v ON_ERROR_STOP=1 -f accepted.sql | python3 -B accepted.py
python3 -B -m unittest discover
```

The query reads one snapshot and links the actual check by user and decision. It does not select the first check or assume a signal filled. TESTNET only. No user or trade identifiers are emitted. A positive judgement alone is insufficient because some automatic rules also store one. Direct rows require model provenance and direction. Triggered plans require the original model read and matching plan. The sideways trial, multi-day breakout, first move after big news, retries and strategy candidates are excluded. Ambiguous joins fail closed.

## Interpretation

- E1 counts actual loss exits and reconciles average exchange prices, contracts, contract value and commission with recorded net results at ledger precision. Report discrepancies separately. Win and loss size, setup, route, active days and signed points per unit explain how win rate and mean can diverge. These are per-trade statistics without portfolio weighting. The database can include later fill corrections. Actual funding is not inferred.
- E2 separates original structure from a price invalidation. Check the armed stop using completed five-minute closes before order creation. Exclude partial candles, including any candle already in progress when armed. Do not infer that a missing interval was safe. A stored price adjustment permits a second check against the signal stop at entry. Never substitute zero when it is absent. These checks do not prove tick ordering or venue trigger behaviour.
- E5 groups conviction at the original decision or plan by market and route. A win is a positive recorded net result. Wilson 95% intervals describe sampling uncertainty under independence. Same-day trades can be correlated. No inference for missing levels or search for a winning threshold.

The local run found gross losses concentrated at recorded stop exits and too little variation to establish calibration. Stop exits identify how positions closed, not whether the stop was the cause. They also include testnet stop-outs that the real market never reached (ADR-0113). The report does not count those separately, so the share of losses at stops can overstate how often the real market went against a trade. No change to automation is justified. 73 decision-study tests passed including the scope, commission, timing and missing-data checks.
