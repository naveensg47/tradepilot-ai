# Matched controls for exits and direction

Exploratory protocol frozen before running the controls on previously inspected ADR 0092 history. Keep all 16 original arms. Isolate each resolved entry at the same open, with the same lagged ATR, funding, fee schedule, stop, horizon and market closure rules. Require exact reproduction of the original. Exclude unresolved control trades from that comparison only.

1. Take half size off at half target (5 Gold or 100 Bitcoin), keep the other half on the original plan. Simulate the early leg independently using the same maker queue and stop-first rule. Average the two net R results on equal initial risk. No stop move, re-entry or trailing. Assume divisible size and proportional costs. The regular manager couples partials with stop changes, which would confound this isolation.
2. Reverse direction at the same open with unchanged distances, size and horizon. Compare on identical timestamps. This tests directional discrimination conditional on original trade selection. It is not a proposal to reverse live signals.

Report net means, matched counts, wins, improved and worsened outcomes, and the effect of the split on original target versus other trades. Require positive mean and improvement across both periods and cost cases per market and model before further independent testing. Never infer portfolio returns since earlier exits can change cooldowns, daily limits and later entries. No new validation sample or promotion.

## Results · neither control qualified

Protocol b69c135 on master f45eb67b56c32f7af09b3a19dba9ca09b096fc2f. [All rows](results.csv) are descriptive and overlap across strategies and cost cases.

- Split improved 11 of 16 means. All 16 remained negative. Of 1,002 resolved records, 431 filled the early leg. The 432 records reaching at least halfway in the excursion study need not all fill because trading through the limit is required.
- Reversing direction improved 14 of 16 means. All 16 remained negative. Two reversals were unresolved at the boundary. The original comparison mean excludes them. Selection on original trade times and asymmetric exit distances prevent attributing the difference solely to direction prediction.

| November baseline | Original mean R | Split mean R | Original matched to reversal | Reverse mean R |
|---|---:|---:|---:|---:|
| Bitcoin pullback | −0.567 | −0.501 | −0.567 | −0.470 |
| Bitcoin stable | −0.697 | −0.673 | −0.697 | −0.185 |
| Gold pullback | −0.080 | −0.108 | −0.080 | −0.215 |
| Gold stable | −0.219 | −0.225 | −0.205 | −0.096 |

Gold pullback split wins rose from 29 to 32 of 66 despite worse mean net R. A higher win count alone does not support changing exits. Delta columns are mean control minus original, split by original target outcome. Better and worse use a tolerance of 1e-8 R.

Run the [paired replay](../paired-replay/README.md) using its original input, then verify in Bash or Zsh from backend.

```sh
grep '^CONTROL,' /private/path/run.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/matched-controls/results.csv)
```
