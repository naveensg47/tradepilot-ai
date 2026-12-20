# Structural walk-forward results · HOLD

The [protocol](../../adr/0104-structure-walk.md) was committed at 26f2bad before replay. No candidate cleared the stressed training rule in any of the twelve symbol-month decisions. Flat has zero exposure and cannot establish a profitable strategy.

## July through 15 December 2026 UTC

| Market | Policy | Trades | Total net R | Stressed trades | Total stressed R |
| --- | --- | ---: | ---: | ---: | ---: |
| BTCUSD | Sweep benchmark | 371 | −223.49 | 326 | −272.38 |
| BTCUSD | Best eligible without positivity test | 163 | −97.55 | 148 | −122.11 |
| XAUTUSD | Sweep benchmark | 356 | −51.26 | 349 | −73.87 |
| XAUTUSD | Best eligible without positivity test | 321 | −36.22 | 313 | −60.58 |

All six structural variants on each market had negative aggregate net R at both costs. Window eligibility differed markedly. BTC retained 406 of 3,628 signals, Gold 3,559 of 3,878 before portfolio checks. These are counts across overlapping strategies. The window reduced Gold continuation losses but increased Gold failure and reclaim losses. The window changes subsequent portfolio admission. A smaller loss with fewer trades cannot establish superior execution.

[Monthly rows](results.csv) include May and June training. First 49 bars warm up May. December is partial. Each row reports cumulative net R and peak-to-trough drawdown within the month. Simulations reset at month boundaries and never use a future exit to select a strategy. The first signal for a month can come from the prior month's final close. Each symbol has independent training, costs and simulated account. BTC uses all hours and Gold the existing research weekend closure. This does not simulate user overrides. Stressed discipline can change the trade count. Do not add drawdowns, sum policies together or treat historical replay as independent prospective evidence.

## Reproduction

Concatenate the headerless May–August and September–December 15 five-minute CSVs in that order (131,904 lines, SHA256 d315ed7d0d659420247c9d82abc9093c1083865476d66864073d130369abf810). Keep raw inputs outside Git. From backend run

```sh
./gradlew --offline :modules:backtest:check :modules:backtest:pairedReplay --args='/private/path/walk.csv structure' > /tmp/walk.log
cd ../docs/validation/structure-walk
grep '^STRUCTURE,' /tmp/walk.log | cut -d, -f2- > /tmp/walk.rows
tail -n +2 results.csv | cmp - /tmp/walk.rows
python3 -B check.py
```

The checker independently reconstructs the two selectors using monthly rows and prints signals, eligible, trades, net R, stressed trades and stressed R.
