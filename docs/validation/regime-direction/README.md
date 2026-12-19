# Direction by regime and trend reclaim

[ADR 0095](../../adr/0095-regime-direction.md) frozen at 92281e0 on master 92295e3f60748f4bc14fa3368e0c5dfe181d212e. The October and November 2026 data were already examined. These results describe historical simulation only.

## Direction independent of stops and targets

Both months combined for stable-playbook-v1 under baseline costs. Each cell shows favourable price moves and positive net outcomes over available endpoints. Compare the market open at entry against a fixed future close. The net calculation includes spread, slippage, taker fees with tax and flat fallback funding. These hypothetical market exits differ from the original bracket fills.

| Market and signal regime | 15 min favourable | 15 min net positive | 60 min favourable | 60 min net positive |
|---|---:|---:|---:|---:|
| Bitcoin trend | 20/59 | 11/59 | 26/59 | 18/59 |
| Bitcoin range | 29/64 | 5/64 | 30/64 | 19/64 |
| Gold trend | 26/57 | 20/57 | 24/57 | 21/57 |
| Gold range | 36/71 | 26/71 | 38/70 | 32/70 |

One Gold range endpoint falls outside the study month at 60 minutes. [Direction rows](direction.csv) separate side, label, strategy, horizon and month. Empty groups are omitted. These counts cover resolved entries only, not every signal. Horizons can overlap. Net-positive frequency alone does not establish positive expectancy.

## Reject the trend replacement

[Full-path replay](reclaim.csv) had less negative total and mean net R in all eight comparisons. All eight means remained negative. Only four to seven resolved trend trades occurred per candidate path. The remainder were range sweeps. At baseline costs November Gold drawdown increased from 14.03R to 14.20R.

After seeing sparse participation, we added a [range-only control](range.csv). Disabling all trend entries beat the candidate on total R in all four Bitcoin cases and one Gold case. Every range-only path also lost. The difference includes later opportunities freed or displaced under portfolio rules. No new rule qualifies for promotion.

## Reproduce

Follow the [original paired replay](../paired-replay/README.md) with the identical private input. From backend run in Bash or Zsh

```sh
for item in DIRECTION:direction RECLAIM:reclaim RANGE:range; do
  grep "^${item%:*}," /private/path/run.log | cut -d, -f2- | diff - <(tail -n +2 "../docs/validation/regime-direction/${item#*:}.csv") || exit 1
done
```
