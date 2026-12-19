# November 2026 paired research replay

**Reject the challenger.** Both experimental arms lost money in both windows and at both cost settings. Neither qualifies for promotion. This is a historical study of two code strategies. It does not estimate the performance of an account or the deployed AI.

The [protocol](../../adr/0092-paired-replay.md) was committed in d1d4585 before scoring. Both arms used the same 26,208 five-minute candles per instrument with no missing opens. The reference takes EMA pullbacks in calm regimes. The challenger waits for three matching regime labels and selects a trend-aligned pullback or a range sweep. No holdout parameter changes were made.

## November at baseline costs

| Instrument and strategy | Closed | Win rate | Mean R | Profit factor | Max drawdown R | Mean cost R |
|---|---:|---:|---:|---:|---:|---:|
| Bitcoin reference | 68 | 36.76% | −0.567 | 0.354 | 38.55 | 0.517 |
| Bitcoin challenger | 60 | 30.00% | −0.697 | 0.277 | 41.84 | 0.520 |
| Gold reference | 66 | 43.94% | −0.080 | 0.806 | 12.64 | 0.136 |
| Gold challenger | 64 | 37.50% | −0.219 | 0.582 | 14.03 | 0.140 |

The challenger converted a greater fraction of its own signals into trades but emitted fewer signals. That denominator changes across arms. Net expectancy and drawdown both worsened. One November Gold reference position was censored. At 1.5× costs, November challenger means were −1.000R for Bitcoin and −0.309R for Gold. October challenger means were −0.765R and −0.253R at baseline costs.

[Aggregate metrics](metrics.csv) also split outcomes by direction, setup family, regime and eight-hour UTC entry band. Each split is a separate view of the same trades. Entry fraction counts all entries including censored positions divided by signals before account limits. Blank ratios are undefined. Mean over standard deviation is per resolved trade, unannualized. Drawdown uses cumulative net R. Costs are the simulator's fees, spread, slippage and funding estimate. They cannot simply be removed to simulate different fills. Sessions are time buckets without holiday or daylight-saving interpretation. Small groups and overlapping evaluation runs do not constitute independent evidence.

## Reproduce offline

Use a private headerless CSV sorted by symbol and open time. Export symbol, integer epoch second, open, high, low, close and volume from research_candle, with source delta:api.india.delta.exchange and timeframe 5m. Include BTCUSD and XAUTUSD for [2026-09-01, 2026-12-01) UTC. Input SHA-256 was b6d02175b83094d53a3fda4d42823f799ba68d3b9fb076e9eb6a1eb88fa62d4b. No credentials or account data are required by the runner.

From backend, run the following using private paths.

```sh
./gradlew --offline :modules:backtest:check :modules:backtest:pairedReplay --args=/private/path/bars.csv > /private/path/run.log
python3 ../tools/decision-study/paired_metrics.py < /private/path/run.log > /private/path/metrics.csv
```

Two local runs produced 1,018 identical result and trade lines. The summary script cross-checks closed counts, net R and drawdown. Simulated stop slippage uses the last closed ATR. No exchange, LLM, new market download, strategy adoption or live risk change occurred. Reusing this holdout to choose new parameters would compromise its independence.

## Cost attribution on the original trade paths

[Cost ledger](costs.csv) uses the same 16 arms as metrics.csv. This is a retrospective diagnostic on previously inspected samples. It does not measure a new strategy or actual exchange charges.

| November, baseline | Closed | Gross R | Fees incl. tax R | Other costs R | Net R | Gross wins erased |
|---|---:|---:|---:|---:|---:|---:|
| Bitcoin pullback | 68 | −0.050 | 0.484 | 0.034 | −0.567 | 3 of 28 |
| Bitcoin stable | 60 | −0.178 | 0.484 | 0.035 | −0.697 | 3 of 21 |
| Gold pullback | 66 | 0.056 | 0.112 | 0.023 | −0.080 | 2 of 31 |
| Gold stable | 64 | −0.079 | 0.113 | 0.028 | −0.219 | 2 of 26 |

Amounts are per resolved trade, rounded independently. October gross means were negative for all four baseline arms. Only November Gold pullbacks had positive gross expectancy at baseline. Fees alone exceeded that margin. The other seven comparisons need better underlying price outcomes on these paths even before trading costs. This cannot identify whether timing, direction or exits caused the shortfall.

Gross adds the simulator's costR back to net. Trade selection, target placement, gaps, stops and cooldowns remain those of the original replay. A zero-cost simulation could follow a different path. Erased counts gross results above 1e-8 R ending at zero or below. Fees include modeled tax. Market fills pay half spread and fixed slippage, maker targets pay neither. Additional stop slippage is the residual after those amounts and funding, checked for unexpected residuals on other exits. Funding uses ADR 0092's conservative flat fallback. Different stress scenarios can have different trade counts.

After running the command above, compare the new ledger and verify the original summary independently.

```sh
grep '^COST,' /private/path/run.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/paired-replay/costs.csv)
cmp /private/path/metrics.csv ../docs/validation/paired-replay/metrics.csv
```

Use Bash or Zsh. No raw trade or account records are included.
