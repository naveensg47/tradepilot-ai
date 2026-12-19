# Matched controls for exits and direction

Exploratory protocol frozen before running the controls on previously inspected ADR 0092 history. Keep all 16 original arms. Isolate each resolved entry at the same open, with the same lagged ATR, funding, fee schedule, stop, horizon and market closure rules. Require exact reproduction of the original. Exclude unresolved control trades from that comparison only.

1. Take half size off at half target (5 Gold or 100 Bitcoin), keep the other half on the original plan. Simulate the early leg independently using the same maker queue and stop-first rule. Average the two net R results on equal initial risk. No stop move, re-entry or trailing. Assume divisible size and proportional costs. The regular manager couples partials with stop changes, which would confound this isolation.
2. Reverse direction at the same open with unchanged distances, size and horizon. Compare on identical timestamps. This tests directional discrimination conditional on original trade selection. It is not a proposal to reverse live signals.

Report net means, matched counts, wins, improved and worsened outcomes, and the effect of the split on original target versus other trades. Require positive mean and improvement across both periods and cost cases per market and model before further independent testing. Never infer portfolio returns since earlier exits can change cooldowns, daily limits and later entries. No new validation sample or promotion.
