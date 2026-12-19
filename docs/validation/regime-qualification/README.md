# Regime qualification · inconclusive

Protocol [0093](../../adr/0093-regime-qualification.md) frozen at 1cdb5ed on master 0d1bc7fd739f4a0d1df0d388dfdd7a3dd66a804f. [All results](results.csv) are offline simulations in units of initial risk.

All eight June instrument and setup pairs lost after costs under both scenarios. Mean reversion also missed the minimum sample on both instruments. No winner advanced to July, so there are no confirmation rows. The August challenger had zero trades and undefined mean R (blank). This provides no evidence of improved entries or profitability.

| August fixed playbook | Costs | Closed | Net R | Drawdown R |
|---|---:|---:|---:|---:|
| BTCUSD | 1x | 74 | −40.69 | 40.69 |
| BTCUSD | 1.5x | 67 | −52.91 | 52.91 |
| XAUTUSD | 1x | 65 | −6.92 | 8.05 |
| XAUTUSD | 1.5x | 64 | −11.28 | 12.35 |

Use the [paired replay export format](../paired-replay/README.md) with May 1 inclusive through September 1 exclusive, 2026 UTC. The 70,848 rows hashed to 1f8c358cc1cc0d1fda78d80db91088745bd4817ef7759c9be4260249610adb6a (SHA-256). From backend run

```sh
./gradlew --offline :modules:backtest:check :modules:backtest:pairedReplay --args='/private/path/bars.csv qualification' > /private/path/run.log
grep '^STUDY,' /private/path/run.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/regime-qualification/results.csv)
```

Use Bash or Zsh. PULL, BREAK, SWEEP and REVERT map to the four families in protocol order. Signals precede position and daily constraints. Each cost scenario follows its own trade path. Fixed costs and five-minute bars cannot establish actual fills or explain live AI hesitation. No runtime selection or risk changes. Next investigate gross movement versus costs on a separate predeclared sample before testing any relaxation.
