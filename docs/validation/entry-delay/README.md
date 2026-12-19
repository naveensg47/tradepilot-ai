# Entry timing sensitivity

Exploratory protocol declared before the delay replay. Reuse already inspected ADR 0092 windows, both arms and both cost scenarios. For every resolved original entry, isolate its direction and simulate it once at the original open and once at the next five-minute open. Require exact reproduction of the original trade. Keep stop and target distances and holding horizon relative to each fill. Use only the previous closed ATR and discard bars beyond each period. Count unavailable delayed entries and unresolved exits separately. Compare matched mean net R and report better, worse and unchanged counts (1e-8 R tolerance).

The original entries reflect portfolio controls. Each isolated pair starts flat, retaining market closure checks but ignoring interactions with other positions and accumulated daily state. Delays may overlap other trades. This does not estimate portfolio returns, AI latency, continued signal validity or the benefit of changing any confirmation rule. No strategy adoption or execution change.

## Results

[Matched results](results.csv) from the protocol at db2fe4b. A one-bar wait increased mean net R in nine of 16 comparisons, with negative delayed means in all 16. Of 1,002 resolved original trades across arms, 1,000 had resolved counterparts. Arms share opportunities across strategies and stress levels, so these are dependent comparisons. No general wait rule is supported.

| November baseline | Matched | Immediate mean R | Delayed mean R | Change R |
|---|---:|---:|---:|---:|
| Bitcoin pullback | 68 | −0.567 | −0.642 | −0.075 |
| Bitcoin stable | 60 | −0.697 | −0.708 | −0.011 |
| Gold pullback | 66 | −0.080 | −0.038 | +0.042 |
| Gold stable | 63 | −0.205 | −0.053 | +0.152 |

One November Gold stable delayed exit per cost setting was unresolved at month end. Its immediate counterpart is excluded from matched means, explaining the difference from the full baseline. No unavailable entries occurred. Better and worse compare delayed net R to original net R, independent of profitability.

Follow the [paired replay instructions](../paired-replay/README.md) using the identical input. From backend, in Bash or Zsh, verify the log with

```sh
grep '^DELAY,' /private/path/run.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/entry-delay/results.csv)
```
