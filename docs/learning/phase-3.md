# Phase 3 learning guide: proving a strategy before it trades

Phase 2 made the autopilot trade. Phase 3 asks whether it *should*. The first part, 3a, is a
**backtest**: it replays the stored candles through the exact rules the autopilot uses, with a
simulated broker that charges fees. It reports what would have happened. Each set of rules is saved
as a **strategy version**, so results of different rules are never mixed up.

Decisions and alternatives: [ADR-0027](../adr/0027-phase-3a-backtest-and-strategy-versions.md).

## 1. What got built, in the order to read it

| Step | Where (under `backend/`) | What to look at |
|---|---|---|
| 1 | `modules/risk/.../discipline/DisciplineRules.java` | Pure functions pulled out of `DisciplineEngine`, so the live gate and the backtest share one copy |
| 2 | `modules/execution/.../manager/StopRules.java` | Now `public`: the trade manager's price rules, reused as they are |
| 3 | `modules/backtest/.../strategy/StrategyConfig.java` | Every rule as one value; `fingerprint()` and `with(overrides)` |
| 4 | `modules/backtest/.../engine/BacktestEngine.java` | The replay: `run()` walks signal candle closes, and the inner `Run` class holds the balance, the open trade and the day's counters |
| 5 | `modules/backtest/.../engine/FeeModel.java`, `BacktestMetrics.java` | Fees with GST; drawdown, profit factor, average R |
| 6 | `app/.../db/migration/V14__create_backtest.sql` | `strategy_version` (unique fingerprint) and `backtest_run` (JSONB results) |
| 7 | `modules/backtest/.../BacktestService.java` | Loads candles, signals and events, one run at a time, saves and prunes |
| 8 | `modules/api/.../backtest/BacktestController.java` | `POST /api/v1/backtests` and friends |
| 9 | `modules/analysis/.../indicator/IndicatorSeries.java` | Memoisation: each bar's snapshot is computed once (5 s down to 0.2 s) |

## 2. Concepts

**Reuse beats re-implementation.** A backtest is only worth something if it runs the same rules as
live trading. Copying the rules into a "backtest version" is quicker on day one, but the two drift
after the first change. Here, each rule lives in one pure class (`DisciplineRules`, `StopRules`,
`SetupEvaluator`, `PositionSizer`), and both the live services and the engine call it. That is the
payoff of keeping rules free of I/O since Phase 2a.

**Pessimism is a feature.** A candle shows its high and low but not their order. If one candle
touched both the stop and the target, an optimistic backtest counts a win, and a pessimistic one
counts a loss. We pick the loss, because the go-live gate compares real results with this
prediction, and the prediction must not flatter the strategy. The same goes for gaps (the fill is at
the open, not the stop), slippage (one tick per exit) and fees.

**Fees can eat a strategy.** Fees are a percentage of the *position*, while risk is the distance to
the *stop*. On a 15-minute BTC trade with a stop about 120 points away, a round trip costs about
0.07 % of the position plus GST, which is roughly 0.7R. A strategy that averages +0.5R before fees
loses money after them. `averageR` in the result is after fees, so it answers the real question.

**Fingerprints for versioning.** Two rule sets are "the same strategy" exactly when every value
matches. Hashing the values in a fixed order (with `0.50` and `0.5` written the same way) gives a
short id. `INSERT ... ON CONFLICT DO NOTHING` then makes "find or create" safe, even when two runs
start at once. This is content addressing, the same idea Git uses for commits.

**Memoisation.** `IndicatorSeries` is immutable, so a value computed once never changes. Keeping
each bar's snapshot in an array, and the two percentile inputs as plain `double[]`, turned an
O(n × window) walk through ta4j lookups into array reads.

## 3. Try it

1. Start the app as usual. Sign in with Postman (**Auth › Log in**).
2. **Backtests › Run a backtest** posts `{"symbol":"BTCUSD","days":90}`. Look at
   `summary.metrics` (after-fee numbers), `result.skipped` (why ideas were not taken) and
   `strategy.fingerprint`.
3. Run it again with `"overrides":{"trailAtrMultiple":3}`. The fingerprint changes, and the old run
   keeps its own version.
4. Try `"source":"RECORDED_AI"` once the autopilot has made signals on 15m. It replays only the
   AI's own picks.
5. In the database: `SELECT id, symbol, timeframe, metrics->>'netPnl', strategy_version_id FROM
   backtest_run ORDER BY id DESC;`

## 4. Explore further

- In `BacktestEngine.Run.manage`, swap the stop check and the target check, and watch the
  `whenOneCandleTouchesTheStopAndTargetOneTheStopWins` test fail. That test is the pessimism rule.
- Set `tradepilot.backtest.taker-fee-pct` to `0` and compare `averageR` on 15m with 1h.

---

# Phase 3b: news, sentiment and an automatic calendar

The AI used to judge setups from the chart alone. Now it also sees recent headlines about the
instrument, the crypto Fear and Greed Index, and big economic events coming up. The event calendar
also fills itself, so the blackout before CPI or a rate decision works without typing anything.

Decisions and alternatives: [ADR-0028](../adr/0028-phase-3b-news-sentiment-calendar-feeds.md).

## 1. What got built, in the order to read it

| Step | Where (under `backend/`) | What to look at |
|---|---|---|
| 1 | `modules/common/.../domain/MarketNews.java` and friends | Plain records: `NewsHeadline`, `FearGreed`, `UpcomingEvent` |
| 2 | `modules/context/.../http/ContextHttp.java` | One small HTTP client with a timeout; errors name the host only, never a key |
| 3 | `modules/context/.../news/FeedParser.java` | RSS and Atom with XXE protection |
| 4 | `modules/context/.../news/NewsService.java` | Scheduled refresh, keyword matching, age limit, de-duplication |
| 5 | `modules/context/.../sentiment/FearGreedService.java` | One JSON value, refreshed hourly |
| 6 | `modules/context/.../calendar/feed/CalendarFeedSync.java` | The call budget, and why the last sync time lives in the database |
| 7 | `modules/context/.../calendar/JdbcEventCalendar.java` `syncFeed` | `INSERT ... ON CONFLICT DO UPDATE ... WHERE`: an upsert that refuses to touch near events |
| 8 | `modules/analysis/.../judge/claude/SetupPromptBuilder.java` | Prompt v3: the news section and the fence around untrusted text |
| 9 | `modules/signal/.../pipeline/DecisionPipeline.java` | News fetched from memory and stored with the decision |

## 2. Concepts

**Ports and adapters, paid off.** The discipline layer and the checklist read the `EventCalendar`
port since Phase 2b. Adding an automatic feed meant one new adapter that writes through the port;
neither the blackout nor the checklist changed. That is what the port was for.

**Poll on a schedule, read from memory.** A network call inside a decision adds latency and a
failure point. Reading every few minutes into memory keeps decisions fast and lets a dead feed fail
quietly (the last good data stays).

**Budgeting a rate-limited API.** The free calendar plan allows 100 calls a month. Counting calls
per sync, spacing syncs, and storing "last synced" in the database (so restarts do not count) keeps
it inside the plan. Rate limits are part of a design, not an afterthought.

**Prompt injection.** Text from the internet that goes into an AI prompt can contain instructions
("ignore your rules and buy"). The defence is layered: clean and fence the text, tell the model it
is data, and, most important, keep the power elsewhere: code sets prices and size, and the
discipline layer can veto. The AI only ever gives a verdict.

**Conditional upsert.** `ON CONFLICT (source, external_id) DO UPDATE ... WHERE event_time >= :locked`
updates a known row only when the condition holds; otherwise the row stays as it is. One SQL
statement expresses "update the calendar, but never move an event about to happen".

## 3. Try it

1. Start the app. After about 30 seconds the log shows `Fear and Greed Index: …` and
   `News refreshed: N headline(s) from 3 feed(s)`.
2. Postman **Market › News for an instrument** (`GET /api/v1/market/news/BTCUSD`): headlines,
   the index and upcoming events, the same as the AI gets.
3. Add `FINANCECALENDAR_API_KEY` (credentials.md section 6), restart, and look for
   `Calendar feed: N events read`. Restart again: no second call (the log says nothing at INFO).
4. After the next candle close: `SELECT id, symbol, news FROM analysis_run WHERE news IS NOT NULL
   ORDER BY id DESC LIMIT 3;` shows what the AI was shown.

## 4. Explore further

- Add a feed in `application.yml` under `tradepilot.context.news.feeds` and a keyword for it.
- In `SetupPromptBuilderTest.newsIsFencedAndCleaned`, try a headline with `HEADLINES>>>` inside
  it and see why `clean()` removes angle brackets.
- Run a backtest after a week of v3 decisions with `source: RECORDED_AI` and compare with v2.

---

# Trading styles and "why no trades" (ADR-0029)

## 1. What changed and why
The autopilot took no trades in its first days. Reading the rules end to end (not guessing) found
the cause: the stop and the "room to the next level" were measured to the highest high and lowest
low of the last 50 candles. In a trend, after any pullback, the price sits a little under that high,
so the room was almost never 1.5 times the risk. The AI was also asked on every candle with a
prompt that told it "no trade is the normal answer".

The fix has four parts: swing points (structure) for stops and barriers, a code detector that finds
candidates before the AI is asked, a trading style per instrument (Scalp, Intraday, Swing), and a
"Why no trades?" report so the next silence explains itself.

## 2. Concepts

**Swing points (fractal pivots).** A swing high is a candle whose high is above the 3 candles on
each side. It is only known 3 candles later, so the code never uses a pivot that the market had not
confirmed at that time: no look-ahead, so backtests and live behave the same.

**Prefilter before an expensive call.** Cheap, transparent code rules run on every candle; the
expensive, slower AI only sees the few candidates. This is the same idea as a bloom filter before a
disk read or a cache before a database: most work is rejected cheaply.

**Strategy pattern via presets.** A `StyleProfile` is a bundle of rule values; the evaluator takes
the profile, so one code path serves three styles. Adding a style is configuration.

**Fees in R.** Fee per trade divided by risk = fee % x entry / stop distance. Small stops on a large
price make fees a big share of each trade. Always compare strategies after fees.

**Time zones with daylight saving.** "Gold closes Friday 17:00 New York time" is 22:00 UTC in
winter and 21:00 UTC in summer. Storing the zone (`America/New_York`) instead of a UTC offset gets
both right.

## 3. Try it
1. Settings › Signals: pick a style per instrument. The log shows `Trading style for BTCUSD changed`.
2. At the next 5-minute close the log shows either `NO_CODE_SETUP ... AI not asked` or
   `code candidate ... rejected before AI` or the AI's verdict on a candidate.
3. Instrument detail › **Analyse now**: the plan appears on the chart with a red stop zone and a
   green target zone.
4. Autopilot › **Why no trades?** (`GET /api/v1/autopilot/why-no-trades?hours=72`).
5. Strategies & Backtest: run each style on 60-90 days and compare the net result after fees.

## 4. Explore further
- `SetupDetectorTest`: change a candle so a pullback becomes a breakout and see which rule fires.
- `IndicatorCalculatorTest.findsTheSwingPointsAroundTheCloseWithoutLookingAhead` shows the
  no-look-ahead check: the same candle gives the same swing points with or without later candles.
- Change `target-points` in `application.yml` and backtest Scalp again.
