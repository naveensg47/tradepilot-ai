# ADR-0083: Policy parity across research, paper and exchange

**Status:** Accepted (2026-12-17; roadmap item IR-16, documentation)

## Context
IR-16 asks to document how the good day (ADR-0072), the swing trail (ADR-0073) and the opening
bell (ADR-0074) differ between research, paper and exchange trading. The comparison has to use the
same data and the same costs, assume no profitability, and add no conservative bias. Adopted
fixed exits (ADR-0031) and the realistic-cost rules of ADR-0067 stay as they are.

The app measures trades in five places. Each one answers a different question, so each keeps
different rules on purpose:

| Short name | Code | Question it answers |
| --- | --- | --- |
| Search | `research.engine.FastSimulator` (ADR-0030, 0032, 0067) | Which code strategy holds up on months it never saw? |
| Backtest | `backtest.engine.BacktestEngine` (ADR-0027) | How would the autopilot's own rules have traded these candles? |
| Map replay | `backtest.mapreplay.MapReplayEngine` (ADR-0063) | What would the AI's stored trade-map ideas have made on 1-minute candles? |
| Paper | `tracker.PaperTradeRules` + `execution.precheck.PaperTradeLedger` (ADR-0019) | How good was the AI's plan as written? |
| Exchange | `execution.manager.TradeManager` + Delta fills (ADR-0024, 0041) | What did the real orders make? |

## Decision: the matrix (as built on master after #144)

| Policy | Search | Backtest | Map replay | Paper | Exchange |
| --- | --- | --- | --- | --- | --- |
| **Good day** (ADR-0072: half size or stop after +2 % by default) | Not modelled | Not modelled | Not modelled (no account) | Applied: paper checks count paper profit only (IR-17) | Applied: exchange profit only (IR-17) |
| **Daily loss** | Net day, as live (R12) | `DisciplineRules.lossLimitHit`, as live | No account | Live rule | Live rule |
| **Exits after TP1, standard plan** | Strategy's own exits (break-even trigger, fixed target) | Half off at TP1, break-even, **ATR trail** | Two rules: all at TP1 or stop, and half at TP1, rest at TP2/TP3 | **None**: the plan as written (stop, TP1/TP2 recorded, TP3 ends at about +3R, time stop) | Half off at TP1, break-even + buffer, **5m swing trail** with ATR fallback, TP2 step |
| **Swing trail** (ADR-0073) | Not modelled | Not modelled (ATR trail) | Not modelled | Not modelled (stop never moves) | On by default |
| **Adopted fixed exits** (ADR-0031) | The tested exits | Not used | Not used | Not used | Kept as placed (`ExitPlan.FIXED`, `FIXED_BREAK_EVEN`) |
| **Opening bell** (ADR-0074) | Not modelled (no AI) | Only through recorded AI signals | Included: its ideas are stored like others | Applied (live reads) | Applied (live reads) |
| **Weekend pause** | Gold closed Fri 17:00 to Sun 18:00 New York (rule) | `MarketHours` | Ideas as stored | Live rule | Live rule |
| **Entry fill** | Next candle open, half spread, slippage, taker fee | Limit at the close for one candle, maker fee | Trigger reached from the arming side; a chase past one third to TP1 is dropped | Full fill on the first touch | Real fill, possibly partial (R05) |
| **Fees, slippage, funding** | All (ADR-0067) | Fees + exit slippage | Fees + slippage | **None** (R09, stated as `paper-v1`) | Real |
| **Stop and target in one candle** | Stop first | Stop first | Path open-low-high-close (up candle) or open-high-low-close | Stop first | Real order book |
| **Data** | Real-market history (ADR-0034) | Stored candles of the run | Real-market 1-minute candles | Live prices | Delta order book |

Reading the matrix:
1. **Same data and costs** only line up between Search and Map replay, which share `CostModel`
   and real-market candles. Backtest uses its own `FeeModel`, and all three model the entry
   differently.
2. **Paper is a plan check, not a fill simulation.** It leaves out fees and every stop move,
   so paper results and exchange results must not be compared trade for trade. The scorecard
   says so (`PaperAssumptions`, R09).
3. **Good day and swing trail exist only in live trading.** No research number includes them, so
   research neither credits nor blames them.
4. **Opening bell** can only be researched through Map replay (its ideas) or recorded signals,
   because it forces an AI read and research runs without the AI.

## What is kept, and why
- The differences above are intended. Each tool measures its own question. Changing one tool to
  match another would change what that tool's numbers mean, and Naveen has not asked for that.
  The requirement document says to ask the owner before changing policy semantics.
- No number was changed by this ADR. It is documentation only. The rows it relies on are already
  pinned by tests: `PaperTradeRulesTest` (paper stop at -1R, TP3 ends the trade), `ScorecardServiceTest`
  (`paper-v1` assumptions), `TradeManagerTest` (swing trail, fixed exits), `FastSimulatorTest`
  (daily-loss parity). A PR that changes one of those rules should update this matrix.

## Open choices for the owner (not done)
- **Model the good day in Search and Backtest.** Results would then match live sizing on strong
  days. This changes research results and adopted-strategy comparisons.
- **Model the swing trail in Backtest and Map replay.** It needs 5m candles in both engines.
- **Fees in paper results.** This was already raised in R09: adding them changes paper limits.

## Alternatives considered
- **One shared simulator for all five.** It would be the cleanest design, but it is a rewrite of
  tested engines with no measured benefit yet. Rejected for now.
- **Make paper trades use the trade manager.** Paper would then look like exchange, but the
  scorecard would stop measuring the AI's plan as written (ADR-0019). Rejected.

## Consequences
- Anyone comparing numbers across tools has one page that says what each number includes.
- The three open choices above are listed in the tracker as owner decisions.
