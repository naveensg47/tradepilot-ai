# Fee-aware first target (ADR-0044)

## The problem in numbers
Gold on Delta: a round trip (entry + exit, taker fees, a little slippage) costs about 3 points.

| TP1 | Gross at TP1 | After ~3 points of costs |
|---|---|---|
| 5 points | +5 | +2 |
| 6 points (new floor) | +6 | +3 |
| 10 points (scalp target) | +10 | +7 |

With half the position banked at TP1 and the rest stopped at break-even, a 5-point TP1 leaves
about 1 point per contract. The floor makes TP1 pay at least one more cost's worth.

## What the code does
`SetupEvaluator.floored` runs on every accepted plan:

- TP1 >= floor: nothing changes.
- TP1 < floor <= TP3: TP1 moves out to the floor (rounded away from the entry); TP2 moves to
  halfway between TP1 and TP3 if it ended up inside TP1.
- TP3 < floor: skipped as `TARGET_BELOW_COSTS`.

The floor comes from `tradepilot.signal.ai-led.cost-points` x `tp1-cost-multiple` (2).

## Concepts
- **Dependency inversion**: `SetupEvaluator` (decision package) only knows the `TargetFloor`
  interface; `CostAwareTargets` (ai-led package) implements it from the settings. No package cycle,
  and tests pass `TargetFloor.NONE` or a lambda.
- **Two constructors**: the old three-argument one (no floor) keeps backtests and tests unchanged;
  Spring uses the `@Autowired` four-argument one.
- **Gross vs net**: always judge a target by what it leaves after costs, not by its distance.

## How to explore
- `CostFloorTest` (long, short, untouched, skipped cases).
- Change `tp1-cost-multiple` to 0 to switch the floor off, or 3 for a stricter one.
