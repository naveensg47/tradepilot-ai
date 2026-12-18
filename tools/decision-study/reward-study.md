# Reward qualification study

Use a read-only TradePilot snapshot and psql -X with ON_ERROR_STOP=1. Bind since and until as UTC timestamps (exclusive end), market as the exact symbol, and cost_floor as a nonnegative price distance. Never infer historical settings from today's defaults.

- reward.sql groups stored low reward decisions by gate and distinguishes fired plans from source decisions. The room parser accepts the current English message suffix. Unknown messages or missing measurements must remain unclassified. The scenario column counts parsed room below the supplied threshold. Message distances use rounded display precision.
- fire-window.sql follows original plans rejected at fire for a recorded TP1 minimum. The baseline remains skipped. Evaluate each plan twice using the same candles. Set cost_floor to zero for the recorded minimum, then supply the desired stricter scenario. The query never reduces the recorded minimum. Compare outcomes before changing any policy.

The observation starts after the fire minute. A qualifying close must stay on the trigger side, within the first third of the move, with room for the requested floor. An original stop or target seen first or on the same bar invalidates it. A missing minute censors the whole window. A floor equal to the full original distance leaves only the exact trigger price. No observations after expiry can qualify.

The historical AI minimum and the later cost-aware target adjustment are separate. That adjustment may move TP1 if a farther target permits it. The stricter scenario holds the original target fixed. It cannot reproduce all decisions. Neither study verifies a new signal, execution, account eligibility or profitability.

## Validation and scope

Read-only queries ran on the local PostgreSQL snapshot for both instruments. Only Gold had matching post-trigger evidence and one-minute coverage. Repeated the Gold study with the original minimum and a stricter scenario. Results are private to the operator. No settings or live paths changed. Next use the original stop, trigger, target and a frozen cost model to compute a price interval before a shadow entry.
