# ADR-0044: Fee-aware first target: TP1 always clears the trading costs

**Status:** Accepted (2026-12-11; applies to ADR-0029, ADR-0035, ADR-0037 and ADR-0039 plans)

## Context
The 10-week real-candle replay showed gold round trips cost about 2.5-3 points (maker 0.02%,
taker 0.05%, plus slippage), against first targets of 5-10 points. The AI's own plan only had to
reach `min-first-target-points` (gold 5), and a price action plan could pull TP1 in to 60% of the
style's points. A trade that banks half at a 5-point TP1 and then stops at break-even keeps
almost nothing after costs. Naveen asked for a TP1 that always clears the costs.

## Decision
1. **One floor for every plan.** TP1 must be at least `tp1-cost-multiple` x the instrument's
   round-trip costs from the entry (`tradepilot.signal.ai-led.cost-points`, `tp1-cost-multiple`
   default 2): gold 3 x 2 = **6 points**, Bitcoin 60 x 2 = 120 points. So a trade that only
   reaches TP1 still keeps about one cost's worth of profit.
2. **Applied in `SetupEvaluator`** to every accepted plan: code candidates, price action setups,
   the AI's own plan and fired ready trades. A port `TargetFloor` (decision package) is
   implemented by `CostAwareTargets` (ai-led settings), so the evaluator stays pure; tests and
   backtests built without it have no floor. Adopted strategies are not floored: they exit as
   tested (their replay already counted fees).
3. **Move, don't block.** A TP1 inside the floor moves out to the floor, rounded away from the
   entry, when the final target lies beyond the floor; TP2 moves to halfway between the new TP1
   and TP3 if it would sit inside TP1. Stop, size and TP3 do not change.
4. **Skip only when it cannot pay.** When even TP3 is inside the floor the trade is skipped with
   the new reason `TARGET_BELOW_COSTS` ("Targets too small to beat costs").
5. **The AI is told.** The read brief now says "TP1 at least 6 points" (the larger of the
   configured minimum and the floor), so most plans arrive already right.

## Alternatives
- **Reject every TP1 under the floor**: cleaner numbers but blocks trades Naveen wants taken,
  when the move is expected to go further anyway.
- **Raise `min-first-target-points` only**: covers the AI's own plan but not code candidates or
  price action plans, and does not follow cost changes.
- **Net the costs out of the targets in the scorecard only**: honest reporting, but does not stop
  the autopilot taking trades that cannot pay.

## Consequences
- Every TP1 shown and traded clears the costs; the partial exit at TP1 (ADR-0026) banks real profit.
- A few trades reach a planned 5-point TP1 but not the moved 6-point one; their stop does not move
  to break-even as early. Acceptable for the higher net per win.
- Costs are configured by hand; if Delta's fees change, update `cost-points`.
