# 0177 — Three frozen offline measurements

Proposed. Measurement only. Parent master 8b039f1b89a0cc0f8c4deb9cdea0c0f870283a2b. No migration or execution change. This registration precedes all study outcomes. No optimization, ranking or AI integration.

## Common design

Delta India research candles, five minutes. UTC. Development from 2025-03-01 for BTCUSD and 2026-06-10 for XAUTUSD to 2026-11-01 exclusive. Keep 2026-11-01 through 2026-12-26 inclusive sealed across all three studies until all rules and code are fixed. Metadata only before registration. Prior unrelated studies used some of these dates, so this is a holdout within this batch only. Use earlier prices solely for lookback. Do not use the A6 prospective period.

Every whole hour, trade long above the mean of the last 50 completed UTC daily closes or short below it. Exclude ties. Require complete input bars for the features and outcome. Wait five minutes, enter at the next open and exit at hour end unless B4 exits earlier. No overlapping positions per series. Both directions pooled within each instrument. All conclusions use net points per unit including ForwardModel spreads, slippage, fees and tax, and ADR 0067 eight-hour signed funding from local hourly rates (adverse 0.01% fallback). No parameter sweep.

## Locked tests in order

1. B1, one alignment rule tested separately on Bitcoin and Gold. Require both the last hourly close versus its 20-hour simple moving average and the last completed four-hour close versus its 20-bar average to agree with the daily direction. Time exit only.
2. B4, Bitcoin only. When twice the mean true range of the last 14 full hours exceeds 200 points, replace the 200-point target with that twice-range distance. Keep the same one-range stop in both arms. Primary statistic is the paired change in net points relative to the identical change at random entries. Apply one tick penetration for targets, adverse stop priority, gap slippage and an extra 5% of hourly ATR on stops. Also show both arms at random entries.
3. B3, Gold only. In the daily direction require the previous hourly close to be on the trend side of its 20-hour average. The latest hour must touch that prior average and close back on the trend side. Time exit only. No squeeze or breakout alternative.

## Accounting and interpretation

Three candidate rules, four market tests. Including B4's fixed comparator gives five measured market/exit series. Count the comparator too for a conservative family of five. No alternate choices based on development. For each test compare the selected mean against 9,999 random sets of distinct eligible hours with the same counts per UTC Monday week and daily trend side. Preserve full matched sets even when a stratum offers little choice. Also flip whole weeks of selected minus expected contributions together 9,999 times. Fixed seed 177. One-sided plus-one p values. Require both probabilities at most 0.01, positive net, positive excess and at least eight informative weeks in the final period for a research lead only. Never authorize trading. Record failures, missing inputs and fallback funding. Earlier A-series and strategy searches are prior exploration outside this family. No claim of global significance.
