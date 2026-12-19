# Halfway protection sensitivity

Exploratory test prompted by the ADR 0094 results on these same dates. No independent holdout. Use ADR 0092 without changing signals, cost cases, initial risk, daily rules, horizons or targets. For both strategies rerun the whole path with the existing simulator's entry-price stop effective from the next bar after half target distance (5 Gold or 100 Bitcoin). It can still lose fees and slippage or gap through entry. Do not assume identical later trades.

Report net R, mean R, peak-to-trough drawdown, closed counts and entry-stop losses. Match resolved trades by open time and direction to count lost target fills and changes in coverage. Require positive mean, better total R and no larger drawdown across both months and both costs per strategy and market to merit independent replication. No promotion.
