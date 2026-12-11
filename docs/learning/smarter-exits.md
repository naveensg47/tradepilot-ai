# Smarter exits: TP1, TP2, TP3 (ADR-0041)

## What changed
A trade now leaves in up to three steps:

| Price reaches | What the manager does | Stage |
|---|---|---|
| Target 1 | Takes half off at market, moves the stop to entry + 0.1 % (fees) | BREAK_EVEN |
| Candle closes after TP1 | Trails the stop 2 ATR behind the best price | TRAILING |
| Target 2 | Takes half of what is left off, locks the stop at TP1 or 1 ATR behind the best price | SECURED |
| Candle closes after TP2 | Trails the stop 1 ATR behind the best price, never below TP1 | SECURED |
| Target 3 | The take-profit waiting on Delta closes the rest | (reconciliation closes it) |

Example, gold long at 3,700 with 4 contracts, TP1 3,710, TP2 3,720, TP3 3,735, ATR 4:
TP1 banks 2 contracts (+10 each) and moves the stop to ~3,703.7. TP2 banks 1 more (+20) and moves
the stop to 3,716 (1 ATR behind 3,720, tighter than TP1). The last contract either trails out
above 3,716 or reaches 3,735.

## Concepts
- **Scaling out**: closing a position in parts turns open profit into realised profit as the move
  proves itself, so a reversal costs less. The price is a smaller win on the part that would have
  run to TP3.
- **State machine**: `ManagementStage` (INITIAL -> BREAK_EVEN -> TRAILING -> SECURED, or EXITING)
  is saved in `trade_management` after every step, so a restart carries on exactly where it was.
- **Idempotent orders**: every partial has a fixed client order id (`tm1-`, `tm2-`). If Delta's
  answer is lost, the manager looks the order up instead of sending it again.
- **Stops only tighten**: `StopRules.tightens` refuses any move that loosens the stop, which is why
  the closer trail can never fall below the TP1 lock.

## How to explore
- `TradeManager.onTarget2` and `lockProfit` for the new step; `trail` for the closer trail.
- `TradeManagerTest` cases `target2BanksASecondPartAndLocksTheStopInProfit` and
  `afterTarget2TheStopTrailsCloserAndNeverBelowTarget1`.
- Settings `tradepilot.trading.manager.target2-fraction` and `secured-trail-atr-multiple` in
  `application.yml`.
- On a running app: `GET /api/v1/autopilot/trades` shows `plan.target2`, `plan.target2HitAt` and
  `plan.stage` = `SECURED`.
