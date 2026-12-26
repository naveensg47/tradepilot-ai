# ADR-0032: Regime playbooks: one strategy per kind of market, found and tested together

**Status:** Accepted (2026-12-10; Phase 3, builds on ADR-0015 regime switch, ADR-0030 strategy lab and ADR-0031 adopted strategies)

_Changed by [ADR-0136](0136-strategies-beside-the-ai.md): adopted strategies now run beside the AI's own reads, one per style._

## Context
ADR-0015 added a code regime classifier (trending up, trending down, ranging, chaotic) and planned
"per-regime playbooks, backtested" for Phase 3. Live, the label only did two things: chaotic means
stay out, and the AI sees it as context. The strategy lab (ADR-0030) looks for one strategy per
instrument and style that works across the whole two years.

That is a weak spot. Setup families are made for one kind of market: a breakout or a trend pullback
earns its money in trends and bleeds in sideways chop; a mean-reversion (RSI back from an extreme)
earns sideways and gets run over in trends. A single "all-weather" strategy averages those periods,
so a good trend strategy can be rejected because of its sideways months, and the trader never sees
where its edge comes from. Naveen's priority is better real trades: the autopilot should use the
right tool for the market it is in, and stand aside when it has none.

The research search also replayed signals in chaotic markets, which the live pipeline never trades,
so its numbers included trades the autopilot would not take.

## Decision

### 1. Label every research candle with the live classifier
`RegimeLabeller` (backtest module, `research.regime`) runs the same `RegimeClassifier` and
indicators the live pipeline uses over the whole research history, one label per candle, using only
candles up to that one (no look-ahead). Live, the pipeline loads `tradepilot.signal.lookback-bars`
(2,500) candles, so its ATR and band-width percentiles see at most that much history; the labeller
caps the percentile window the same way, so a research label is the label the autopilot would have
seen. Two years of 5-minute candles take about 5 seconds.

### 2. Search per kind of market
With labels, the search (still code only, no AI calls) now:

- drops signals in **chaotic** markets for every strategy, as live does. The "all markets" results
  therefore change slightly for future searches; stored searches are not recomputed.
- replays the same grid three more times with signals kept only in **trending** markets, only in
  trending markets **in the trend's direction** ("with the trend only"), and only in **sideways**
  (ranging) markets. A part needs half the usual training trades (it trades in only some markets).
- splits every result by market kind ("made 14R in trends, lost 6R sideways"), shown with each
  strategy.

### 3. Build and judge the playbook as one system
Per instrument, style and candle size, the best three trending parts and the best three sideways
parts (by training score) are combined in every way, including "no strategy" for one kind of market
(stand aside then). Each combination is replayed **together**: one account, one trade at a time,
the account's daily limits shared, each trade following the exit plan of the part that made it
(`FastSimulator` gained multi-plan replay). The combination with the best training score is chosen,
then judged on the unseen months with the same verdict rules as single strategies. Choosing still
uses only the training months, so the verdict stays honest.

Why one candle size per playbook: the live pipeline runs once per candle close of one candle size
per instrument, and the regime must be measured on the candles the part was tested on. Mixed sizes
would mean two pipelines on one instrument and possibly two overlapping trades, which the tests
never saw.

### 4. Adopt a playbook
`POST /api/v1/adopted-playbooks {searchId, playbookId}` stores each part as an `adopted_strategy`
row with its `regime` (TRENDING or RANGING) and a shared `playbook_id` (Flyway V19). Adopting a
playbook replaces whatever that instrument and style used (single strategy or playbook) and vice
versa; retiring any part retires the whole playbook. A playbook that FAILED on the unseen months
cannot be adopted. The unique index allows one active row per user, instrument, style and market
kind.

### 5. Live: the regime picks the strategy
`AdoptedStrategies.forSignals` now returns a `StrategyInForce`: one strategy or every part of one
playbook. At each candle close, after the unchanged chaotic check:

- trending up or down uses the trending part, ranging uses the sideways part;
- a kind of market with no part: **stand aside, no AI call** (new skip reason
  `PLAYBOOK_STANDS_ASIDE`, shown on "Why no trades");
- a "with the trend only" part skips a signal against the trend label (`COUNTER_TREND`);
- everything else is ADR-0031 unchanged: the part's own entry rule, fixed stop and target, AI
  confirmation, discipline layer, and the trade manager following its break-even and time limit.
  The signal records the part's `adopted_strategy_id`, so each trade shows which part took it.

## Alternatives considered
- **Hand-written playbooks** (for example "trend: pullback 9/21, range: RSI 30") with no search.
  Rejected: untested rules are what ADR-0030 set out to stop.
- **Adopt any single strategy per regime independently.** Rejected: parts chosen alone were never
  replayed together, so their shared-account result (daily limits, one trade at a time) was unknown,
  and candle sizes could differ.
- **Let the AI choose the strategy from the regime.** Rejected: not repeatable or backtestable, and
  it costs AI calls; the regime is a code rule by design (ADR-0015).
- **Separate trending-up and trending-down slots.** Deferred: it halves the trades per part, making
  results noisier; "with the trend only" captures the main difference.

## Consequences
- Searches run about four times as many replays; still seconds for the replays, plus about 5 s of
  labelling per candle size. `tradepilot.research.playbook-parts` (default 3, 0 = off) bounds it.
- Search results and adoptions stored before this change load unchanged (no regime, no playbook).
- Live and research regimes can still differ slightly: live replays only the last 48 candles for
  the label's hysteresis, research carries it through the whole history.
- Untested on the testnet like ADR-0031: Naveen needs to run a search, adopt a playbook and watch
  the log line "Adopted playbook ..." and the "Playbook stands aside" entries in Why no trades.
