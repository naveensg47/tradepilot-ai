# Learning note: why halving a limit may change nothing

**The bug in one line:** `min(30, 3)` and `min(15, 3)` are both 3.

- **A limit is not a size.** Halving a limit only matters when that limit is the one in force. To
  promise "half size", take the half from the result, or from every input of the `min`.
- **Test away from the defaults.** The old tests used a 3% setting and a 3% signal, the one case where
  halving the setting works. `PreTradeGateTest` now uses 30% as well.
- **Follow a number to the end.** Risk becomes contracts in `PositionSizer`, where the leverage cap and
  rounding can hide a change again. That is why the share is applied to the contracts too.

**Explore:** `SizeCut`, then `PreTradeGate.check`, then `PositionSizer.sizeWithCut`. Set your risk to
30 in a test and watch each step. Decision: [ADR-0127](../adr/0127-safety-modes-cut-the-trade.md).
