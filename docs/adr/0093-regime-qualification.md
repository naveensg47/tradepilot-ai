# 0093 · Can prior evidence select a better playbook?

Frozen offline protocol, 19 December 2026, before scoring. No promotion or runtime wiring.

Use the same instruments, 5m feed, three stable labels, aligned trends, exits, daily rules, censoring and cost scenarios as ADR 0092. Evaluate calendar months in UTC from flat with May 2026 as initial warmup. Cut history at each window end before labelling. This retrospective block is separate from 0092 and may overlap other research.

For each instrument separately, test each slot alone during June. Trend candidates in priority order are pullback (9,21) and breakout (20,50). Range candidates are sweep reclaim (20) and mean reversion (30). Require 30 resolved trades and positive mean net R at both normal and 1.5x costs. Pick highest stressed mean among eligible candidates, retaining first on ties. In July retest only each winner with minimum 15 per scenario and positive means. Otherwise leave that slot empty. These sample floors are exploratory.

In August compare the frozen combination against stable-playbook-v1 on identical bars and both costs. Report total net R, mean R, drawdown and coverage. Require at least 15 resolved challenger trades per scenario, positive mean, higher total R and no worse drawdown in both for further study per instrument. Abstention is inconclusive. No resetting thresholds after inspection. Even a pass needs independent replication and paper validation.
