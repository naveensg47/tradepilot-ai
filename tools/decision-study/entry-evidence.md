# Entry evidence

Run locally from this directory with Python 3.10+, psql, a read-only local database connection configured through libpq, and TRADEPILOT_TRADING_EXCHANGE_OWNER_ID already set. The pipe contains private rows. Do not log or upload it.

```sh
set -o pipefail
psql -XqAt -v ON_ERROR_STOP=1 -f entry_evidence.sql | python3 -B entry_evidence.py
python3 -B -m unittest discover
```

Use --details on the Python command only for private fill times and individual measurements. Summary output also belongs to the account holder. One read-only snapshot contains the first exchange check per owner and decision, that check’s TESTNET fills, shared plans and completed five-minute candles. A pre-trade check alone does not prove venue. The report excludes adopted strategies, post-trade opinions and stop-out retries.

## Reading the output

- A2 reports model milliseconds across decisions and direct close-to-fill seconds across timestamped fills. For fills with a stored testnet adjustment it also reports seconds from decision, directional points moved from candle close or trigger, and that move divided by the original distance to target one. Negative means a better price. Missing adjustments stay unknown. The 25% count is descriptive. No tick series exists here to isolate movement during model inference.
- A5 shows count and average net points per unit under standard and 1.5× costs. Actual score-only blocks, mixed blocks, other blocks and allowed ideas remain separate. The simulation starts at the first five-minute open strictly after the decision and ends after twelve bars. Exclude missing windows and opens outside the original stop and target. This measures a common opportunity, independent of actual entry and management.
- A4 shows the same metrics split by whether the planned target after stressed fees and entry friction covers a stressed stop loss. Separately count targets unable to pay costs. Use the signal’s target and stop. No assumed minimum score or forced 200-point target.
- A3 compares immediate, confirmation and pullback on the same allowed paths. Fields are immediate mean, delayed mean, fraction entered, then both means under stress. Within three bars require a directional close beyond the initial open. Pullback also requires an opposing excursion through that open on the confirming bar. Enter on the next open. A spent target, stop, invalid open or absent confirmation earns zero in the delayed arm. Use the last 50 completed UTC daily closes as a direction check. Missing trend history stays separate. These five-minute alternatives cannot reproduce sub-minute delay.
- A1 counts ended plans, fired plans, alerts, alerts followed by firing, and median minutes of notice among hits. Two complete post-creation candles must show a shrinking distance to within half the frozen ATR before a trigger touch. Stop at a gap or plan end. The alert never enters a trade.

## Model limits and validation

The five-minute source is the local market candle table. No testnet fills determine simulated returns. Use ForwardModel maker/taker rates with GST, tick slippage, half spread, one tick of target penetration, 5% of trailing 14-bar true range average as extra stop slip, and flat adverse eight-hour funding. Stress scales rates, slips, spread and funding. Stops win ties and gaps use the worse open. The source lacks intrabar ordering. Results overlap and cannot be added as portfolio returns. Recheck constants if ForwardModel changes.

Validated against master a4814ccb6cb5697f8772a11418774c3f0889b60a with a private local read-only run and 22 passing decision-study tests. No private values committed. The historical study does not support lowering the score threshold, deploying the cost filter or changing entry timing.
