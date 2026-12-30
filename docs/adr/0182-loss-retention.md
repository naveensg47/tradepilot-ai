# 0182 — Loss containment and retention before the first target

Proposed offline measurements only, no migration. Register before F outcomes on master 0137cc0b. Reuse the corrected E owner-only TESTNET cohort, including its exclusion of fixed news trades. 11–29 December 2026 UTC is exposed history. All historical estimates are descriptive. No execution, exchange, model, configuration or other experiment changes.

## Fixed questions

- F1. For Bitcoin only, flag at decision time when the original signal's estimated loss to the stop including friction exceeds the net payoff to the first target. Count realized losses of at least 200 points after fees (the existing Bitcoin research distance). Compare flags with unflagged accepted trades by route. Do not optimize the cutoff.
- F2. Divide original stop distance by prior 14 five-minute true ranges averaged at the decision. Compare placement with the latest confirmed opposing swing (strict two bars on each side, latest 24 completed bars). For recorded stop exits distinguish touches on complete in-position bars, boundary-only touches, no observed touch and missing history. Never infer an exchange error from candle data.
- F3. On triggered plans report age and original stop breaches as in E. Freeze the opposing swing at arming. Flag staleness only if a subsequent complete close breaks that swing against the plan before order creation. Do not use resting order waits.
- F4. Before target one, arm after a full close reaches half the distance from the adjusted entry to target one. After a later close surrenders at least half the best favorable closing move since arming, exit at the next open.
- F5. Independently exit at the next open after two consecutive adverse close-to-close moves with the second close below entry for longs or above for shorts. Use only complete in-position bars before target one. Never combine F4 and F5. Charge fees, slippage and funding. Keep unchanged outcomes for abstentions. Show losses saved and winners harmed.
- F6. Four primary comparisons (F4 and F5 by market), no variants. Freeze new TESTNET opens for 17 weeks from 4 January through 2 May 2027 UTC with seven more days for outcome maturity. One assessment on 10 May 2027 UTC. Require at least 30 changed trades on 12 informative UTC decision days, at most 5% unavailable, positive improvement after charging each unknown the worst absolute observed result, and one-sided whole-day sign p at most .0125. Include a random early-exit control. Each rule exit is matched with a random trade of the same market still open at the same age. Require an advantage over its 9,999 seeded draws at the same limit. When every gate passes the verdict is REVIEW if the challenger net is also positive, otherwise LESS LOSS, which means the rule helped but the trades still lost money. No promotion or automated trading even on success. Rules and boundaries remain fixed. Existing A6 and B windows are independent and unchanged.

Use real-market prices where a recorded testnet shift permits alignment. Simulated gains versus ledger returns are sensitive to basis drift and unavailable intrabar sequence. A matching exit on market closes does not prove a fill. Report missing observations, paired opportunities and trade-offs. Keep personal figures local.

## Review changes before the F6 window opened

Made on 30 December 2026, before any F6 trade. Dates, rules, counts and limits are unchanged.

- The first random control drew an exit from anywhere in the same changed trade. That uses hindsight: F4 only fires after a good run and F5 only after a bad one. On made-up prices with no skill F4 passed this control in 93% of runs, and F5 looked worse than random even though neither had an edge. The control now uses other trades open at the same age.
- With 150 made-up trades per run, rules without skill passed 0 of 200 runs each. A lasting price move after the F4 signal was found in about 80 to 100% of runs. F5 fires on most trades, so its control is nearly the same action. It found the same signal in at most about a quarter of runs. A HOLD for F5 is therefore weak evidence against it.
- When prices drift against every entry, F4 can still read LESS LOSS in about 15% of runs. That verdict points to poor entries as much as to a good exit.
- Requiring a positive net alone hid rules that work on losing trades, so that case is now reported as LESS LOSS. REVIEW keeps its original conditions.
