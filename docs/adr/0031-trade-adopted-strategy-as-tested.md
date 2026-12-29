# ADR-0031: The autopilot trades an adopted strategy the way it was tested

**Status:** Accepted (2026-12-10; follow-up to ADR-0030 strategy lab, builds on ADR-0026 trade manager and ADR-0029 trading styles)

_Changed by [ADR-0136](0136-strategies-beside-the-ai.md): adopted strategies now run beside the AI's own reads, one per style._

## Context
ADR-0030 lets the trader adopt a strategy found by the strategy search, one per instrument and
style, but nothing in live trading read it. A strategy is a whole package: a setup family with its
numbers (for example "EMA 9/21 cross"), a candle size, a stop and target in price points, an
optional move of the stop to the entry at some profit, and a time limit. Its unseen-months verdict
only means something if live trading uses **all** of that package. Using only some parts (say the
candle size and the target, but the style's own entry and the manager's partial exit and trailing
stop) would trade a strategy nobody tested.

## Decision

### 1. One entry rule for research and live
`Bars`, `IndicatorCache` and `SetupRules` move from `backtest.research.engine` to a new
`analysis.setup` package. The search and the live pipeline call the same `SetupRules.signals(...)`,
so the rule that passed the search is the rule that fires live. (`signal` cannot depend on
`backtest`, which already depends on `signal`; `analysis` is below both.) `TestBars` becomes an
analysis test fixture shared with the backtest tests.

### 2. Which strategy applies
`AdoptedStrategies.forSignals(symbol, style)` returns the newest adoption in use for the
instrument's **current** style. Signals are made per instrument, not per account, and until per-user
keys (Phase 4) one trader owns the app. Changing the style switches to that style's adoption, or to
the style's own rules when none is adopted. Retiring the adoption on the Strategies page switches
back at the next candle.

`TradingStyleService.current(symbol)` returns the adopted strategy's candle size, so the pipeline
runs on the candles the strategy was tested on. An adoption whose candle size is not stored (not in
`tradepilot.marketdata.timeframes`) is ignored with a warning.

### 3. The pipeline with an adopted strategy
After the market-hours, history and chaotic-regime checks (unchanged):

1. The family's rule is evaluated on the stored candles up to the closed one. **No signal: no AI
   call** (`NO_CODE_SETUP`, "No signal from the adopted strategy ..."). The style's setup detector
   is not used.
2. Levels are the strategy's: stop and target exactly its points from the close (rounded to the
   tick). Target 1, 2 and 3 are all the target, so the bracket's take-profit on Delta closes the
   whole trade there, as in the test.
3. Before the AI: the size must fit the risk budget (`SIZE_TOO_SMALL`), as for every signal.
4. **The AI still confirms** with news, sentiment and funding (Naveen's "trade on live analysis
   including sentiment and news"). It must agree there is a trade, in the strategy's direction, at
   the style's minimum conviction. Disagreement is `NO_SETUP` with the AI's reason.
5. The swing-level reward check and the counter-trend rule do **not** apply: the strategy was tested
   without them (a mean-reversion strategy is counter-trend by design). The checklist score, the
   discipline layer and the kill switch apply unchanged.

The signal row records `adopted_strategy_id`, `strategy_candidate`, `break_even_at_r` and
`time_stop_bars` (Flyway V18), so every trade can be traced to the strategy that made it.

### 4. The trade manager follows the strategy's exits
`trade_management.exit_plan` (V18) is `STANDARD` for the style's own signals (unchanged: partial
exit at target 1, break-even plus fees, trailing stop, time stop before target 1, early exit on an
opposite signal). For an adopted strategy's trade it is:

- `FIXED`: stop and target stay as placed on Delta; the trade is closed at market when the
  strategy's time limit (its candles x candle size, from the entry) is reached.
- `FIXED_BREAK_EVEN`: as `FIXED`, and once the price reaches `breakEvenAtR` x the risk, the stop
  moves to the **exact entry** (the search's rule), once.

No partial exit, no trailing stop and no early exit, because the test had none of them.

## Alternatives considered
- **Only take the candle size, stop and target; keep the style's entry and the manager's exits.**
  Smallest change, but trades a strategy that was never tested. Rejected.
- **Skip the AI for adopted strategies.** Closest to the test (the search makes no AI calls), and
  saves AI spend. Rejected for now: Naveen wants news and sentiment to count, and the AI can only
  remove trades, never add them, so it cannot make results worse than "fewer trades". Revisit if
  the AI vetoes most good signals.
- **Keep the counter-trend rule.** Safer-sounding, but it would silently drop half of a
  mean-reversion strategy's trades and make live results incomparable with its test.
- **Store the exit rules in a new table keyed by trade.** The signal row already holds the plan the
  trade was made from; four columns there keep one source of truth.

## Consequences
- Live entries can differ slightly from the test: the test enters at the next candle's open, live
  enters at the close price with a bracket order, and the AI vetoes some signals.
- Indicators are computed on the last 2,500 stored candles instead of two years; EMAs settle within
  a few hundred candles, so the same signals fire.
- Adoption is now a live trading switch. The Strategies page should say so (frontend follow-up
  wording); the Positions page words the fixed plans.
- Next ADR is 0032.
