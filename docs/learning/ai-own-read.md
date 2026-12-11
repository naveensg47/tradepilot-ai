# Learning note: letting the AI read the market itself (ADR-0037)

## What changed
Before: code looked for a setup (indicators or price action). No setup meant no AI call, so on many
candles nobody looked at the chart at all.

Now: when code finds nothing, the AI still reads the market every 15 minutes for gold. It sees the
same facts a trader sees: today's and yesterday's high and low, support and resistance, the trend
structure, the last candles, and the latest gold, crude, dollar and Fed headlines. If it sees a
trade, it writes its own stop and TP1, TP2 and TP3. Code checks those prices and sizes the trade.

## Concepts
- **Separation of judgement and control.** The model decides *what* and *where*; code decides *how
  much* and *whether it is allowed*. Each part does what it is good at, and a bad answer can never
  size a trade or skip the risk checks.
- **Validate model output like user input.** Structured outputs guarantee the JSON *shape*;
  `SetupEvaluator.evaluateAiPlan` checks the *meaning*: stop on the right side, sensible distance,
  targets beyond the costs, reward above risk.
- **Budget as a design constraint.** Calls are aligned to the clock (`every: 15m`) and capped at a
  share of the daily budget, so the cost is predictable whatever the candle size.
- **Feature flags.** `tradepilot.signal.ai-led.enabled` turns the whole path off without a deploy
  of new code.

## Patterns used
- Strategy-like functions: the pipeline passes the rule that turns the AI's verdict into a plan
  (`judgement -> evaluator.evaluateAiPlan(...)`) into the shared `evaluate` step.
- Telescoping constructors kept for older tests, with one `@Autowired` constructor for Spring.

## How to explore
1. Read `SetupPromptBuilder` (prompt `setup-judge-v6`) and `ClaudeVerdict` (the answer schema).
2. Follow `DecisionPipeline.ownReadOr` from a code skip to the stored decision.
3. Run `AiPlanEvaluationTest` and change a price to see which check rejects it.
4. In the logs, look for "the AI reads the market itself" and the SIGNAL or SKIPPED line after it.

## Learning from its own results
`RecentCalls` turns the scorecard into a few lines for the prompt (wins and losses by direction and
by setup, last results). This is "in-context learning": the model is not retrained, it simply sees
its own recent record each time and adjusts. Try it: run `RecentCallsTest` and read the text the AI
would get.

## Ready trades: not missing fast moves (ADR-0039)
The AI reads every 5 minutes in the London and New York opens, every 30 minutes otherwise. That still
leaves gaps, so each read can also leave "ready trades": "buy if the price reaches 4012, stop 4004,
TP1 4020". `ReadyTradeWatcher` listens to every live price (many per second) and only looks the
instrument up in memory, so it costs nothing. When a trigger trades, `ReadyTradeFirer` builds the
signal on its own thread.

Concepts:
- **Event-driven design.** Price ticks are events; the watcher reacts in microseconds. The slow work
  (database, checks) runs on another thread with `@Async`.
- **Idempotency.** `UPDATE ... WHERE status = 'WAITING'` closes a ready trade exactly once, even with
  two app instances.
- **Top-down analysis.** The bigger charts set the direction and levels; the small chart times the
  entry. `MultiFrameView` gives the AI the 4h, 1h and 15m reads next to the 5m candles.

Try it: run `ReadyTradeBookTest` and `DecisionPipelineOwnReadTest`, then call
`GET /api/v1/insights/ready-trades` while the app runs.
