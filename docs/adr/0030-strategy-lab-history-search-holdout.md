# ADR-0030: Strategy lab: two years of real-market history, a code-only strategy search checked on unseen months, adopt per instrument and style

**Status:** Accepted (2026-12-10; builds on ADR-0027 backtest, ADR-0029 trading styles)

## Context
Naveen (2026-12-10): "we can do back testing on last 1y or 2y data and generate some strategies or
algos that can work on current market". Three things stood in the way:

1. **History.** The live candle table keeps about 90 days of *testnet* candles (ADR-0025). Testnet
   prices are partly synthetic and its history is short. Two years is needed to see several market
   moods (trend up, trend down, chop).
2. **Speed.** The Phase 3a engine (ADR-0027) is faithful but uses `BigDecimal` candles and the full
   signal pipeline: about a second per 90-day run. A search tries about a thousand rule sets on up to
   two years of 5-minute candles (210,000 per instrument).
3. **Overfitting.** Trying many rule sets and keeping the best one on the same data *always* finds
   something that "worked" in the past. That is the main way backtests lie.

## Decision

### 1. Research history from the real market's public API
A new port `HistoricalCandleSource` (common) is implemented by `DeltaHistoricalCandleSource`: an
**unsigned** client on `tradepilot.exchange.delta-history.base-url` (default
`https://api.india.delta.exchange`), paging `/v2/history/candles` 2000 candles at a time at 4
requests/second. No key: history is public, and nothing is ever traded through this client.

Candles go to their own table `research_candle` (Flyway V17), never into `candle`, so research
prices never mix with the testnet prices the autopilot trades on. `research_history` remembers how
far back the backfill already asked, so the empty years before an instrument was listed are not
re-requested. The first search downloads 5m, 15m, 1h and 4h for each instrument (~150 pages, a
few minutes); later searches only add the newest candles.

### 2. A fast, pessimistic research replay
`research.engine` works on primitive arrays (`Bars`, `IndicatorCache`) and returns results **in R
after fees**, which do not depend on position size. Rules chosen to never flatter a strategy:
entry at the next candle's open with taker fee + 1 tick slippage; stop before target when one
candle touches both; gap through the stop fills at the open; break-even counts from the next
candle; one trade at a time; the account's own discipline limits (trades per day, daily loss as R,
break after a losing streak) and the gold weekend pause (ADR-0029) apply. Fees and slippage come
from `tradepilot.backtest.*`, shared with ADR-0027.

Two years for every style and instrument (~1,100 rule sets) runs in **under 2 seconds** of CPU; the
download dominates.

### 3. What is searched
Per style (configurable in `tradepilot.research.styles`): candle sizes, a time stop, and stop and
target distances **in price points per instrument**, because that is how Naveen thinks (gold
8-10 points, BTC at least 200):

| Style | Candles | Time stop | BTC stop / target | Gold stop / target |
| --- | --- | --- | --- | --- |
| Scalp | 5m, 15m | 12 candles | 150-300 / 200-400 | 5-8 / 8-12 |
| Intraday | 15m, 1h | 24 candles | 300-500 / 400-900 | 8-12 / 12-25 |
| Swing | 1h, 4h | 60 candles | 800-1200 / 1500-2500 | 20-35 / 40-70 |

times four transparent setup families (`SetupRules`): trend pullback, breakout, EMA cross and RSI
mean reversion, two parameter sets each, and break-even at +1R on or off.

### 4. Choose on old months, judge on unseen months (holdout)
For each instrument the history is split: the older **70%** is training, the newest **30%** is
held out. Every rule set is replayed once; **only training results choose** (expectancy x
square root of trades, at least 30 trades, positive). The best two per style, candle size and
family are then judged on the held-out months, which played no part in choosing:

- **Held up**: at least 15 unseen trades, at least +0.05R per trade, profit factor at least 1.15,
  and profitable in at least half of the quarters.
- **Promising**: at least 5 unseen trades and at least +0.03R per trade.
- **Did not hold up**: anything else. It **cannot be adopted**.

The newest months are the held-out part on purpose: they are the closest thing to "the current
market". The last 90 days are shown separately.

### 5. Adopt per instrument and style
`adopted_strategy` keeps one active strategy per account, instrument and style (partial unique
index), and every replaced one with its `retired_at`, so later we can say which rules were live when
a trade was taken. The port `AdoptedStrategies` (common) lets the signal pipeline read it without
depending on the backtest module. **Wiring the live pipeline to prefer an adopted strategy's
candle size, stop and target is a follow-up PR** after ADR-0029's pipeline lands (agreed with that
work), so this PR changes no live trading behaviour. (Done in ADR-0031.)

### 6. Runs in the background
`POST /api/v1/strategy-searches` returns 202 at once; a single worker thread runs one search at a
time (409 while busy) and writes a progress line; the UI polls. Searches interrupted by a restart are
marked failed at startup. 20 searches are kept per account.

## Alternatives considered
- **Reuse the Phase 3a engine for the search.** Exact same rules as live, but ~1 s x 1,100 runs and
  a full pipeline per candle: tens of minutes. Rejected for the search; it stays the tool to check
  one rule set in detail.
- **Walk-forward with rolling re-optimisation.** More honest still, but it evaluates a *method*,
  not one adoptable rule set, and is harder to explain. Chosen instead: one clean holdout plus a
  quarter-by-quarter consistency count. Walk-forward can be added later as a stricter verdict.
- **Store research candles in `candle` with a source column.** One table, but every live query
  would need a filter and a mistake would feed real-market prices to testnet trading. Rejected.
- **Testnet history.** Short and partly synthetic. Rejected for research.
- **Paid data (Kaiko, CryptoCompare, TradingView export).** Not needed while Delta's public API has
  the history; free-tools rule.
- **Let the AI invent strategies.** Costs money, cannot be replayed exactly, and is the easiest way
  to overfit. The search makes **no AI calls**.

## Consequences
- The trader sees, per instrument and style, which simple strategies survived months they never
  saw, after fees, and can adopt one.
- With ~1,100 rule sets tried, a few will pass the holdout by luck. The quarter consistency rule and
  the minimum trade counts reduce that; the paper/testnet run before live (ADR-0014) remains the
  final check.
- Research uses fixed point distances; when price levels change a lot (BTC doubling), point
  stops get relatively tighter. Re-run the search every month or two.
- The cloud container cannot reach Delta; the history download was verified against a local fake
  server only. Naveen's first real run will show how far back Delta's history goes for XAUTUSD.

## Amendment 1 (2026-12-17): a sealed training cutoff, live daily-loss parity, versioned rules (R12)

**Problem.**
- **Training leaked past the cutoff.** A training result counted every trade *entered* before
  the cutoff. A trade entered just before the cutoff and closed on the unseen candles brought
  unseen prices into a training result, so changing the unseen months could change which
  strategies were chosen.
- **Daily loss was stricter than live.** The research replay's daily loss limit added up only
  the losing trades. The live discipline layer counts the day's *net* realised result, where
  wins offset losses. Research therefore stopped some days earlier than the autopilot would. That
  is a conservative bias the requirement rules out.
- **Results were not versioned.** Stored results did not say which rules they were found
  under.

**Decision.**
- `SliceStats.of(trades, from, to, riskPct, exitBy)` counts only trades that also closed by
  `exitBy`. Every training figure passes the cutoff: the training score, the plateau
  neighbours, the playbook choice and the training folds. A trade still open at the cutoff
  counts in no training figure. Unseen, recent and stressed figures are unchanged.
- `FastSimulator` tracks the day's net result in R (`lossToday -= r` for every trade) and
  stops new entries when it reaches `dailyLossR`. This is the same boundary as
  `DisciplineRules.lossLimitHit`.
- `StrategySearch.RULES_VERSION = "research-v2"` is stored in each new `SearchResult`
  (`rulesVersion`). Older stored searches read `null`, meaning v1. Costs stay as ADR-0067 set
  them, and v2 records the two rule changes above.
- Good-day protection, the swing trail and the opening bell are still not modelled in research.
  Comparing them across research, paper and exchange is IR-16.

**Evidence.**
- `SliceStatsTest`. Its leakage cases fail on the old rule.
- `FastSimulatorTest.theDailyLossLimitCountsTheDaysNetResultLikeTheLiveRules`, which checks
  each step against `DisciplineRules.lossLimitHit` and fails on the old gross rule.
- `StrategySearchTest.changingTheUnseenMonthsRightFromTheCutoffChangesNoTrainingResultOrChoice`.
  It is an acceptance fixture, but on this synthetic history it also passed before the fix,
  because no chosen strategy held a trade across the cutoff.
