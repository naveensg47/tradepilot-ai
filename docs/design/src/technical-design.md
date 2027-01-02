---
title: "TradePilot AI"
subtitle: "Technical Design (Low-Level Design)"
author: "Naveen (owner) · prepared with Claude"
date: "Version 1.3 · 27 December 2026"
---

# Document control

| Field | Value |
|---|---|
| Document | Technical Design (low-level design) |
| Version | 1.3 (code as of 27 December 2026, up to ADR-0160 and migration V80). The module sections keep the design of the phase they name; "Trade sources since December" lists what was added after them |
| Owner | Naveen |
| Status | Draft for review |
| Companion documents | Architecture and HLD: `TradePilot-Architecture-HLD.docx`; ADRs in `docs/adr/`; learning notes in `docs/learning/`; credentials guide `docs/setup/credentials.md` |
| Diagram sources | `docs/design/diagrams/*.mmd` (Mermaid). Regenerate with `docs/design/tools/build-docs.sh` |

This document describes how the system is built: technology versions, repository layout, the design of each built module, interfaces, configuration, data, error handling, testing and delivery. Read the HLD first for the big picture.

# Technology stack

| Layer | Choice | Version | Why |
|---|---|---|---|
| Language | Java (Temurin) | 21 | Records, sealed interfaces, pattern matching, virtual threads |
| Framework | Spring Boot (Spring Framework 7, Jackson 3) | 4.1.3 | Current supported line (ADR-0002) |
| Build | Gradle, Kotlin DSL, version catalog, `buildSrc` convention plugin | wrapper in repo | Small module build files, incremental builds (ADR-0005) |
| HTTP client | Spring `RestClient` on the JDK `HttpClient` | Boot-managed | Readable blocking code on virtual threads |
| WebSocket client | JDK `java.net.http.WebSocket` | JDK 21 | No extra dependency; built-in back-pressure (ADR-0007) |
| Resilience | Resilience4j retry and rate limiter | 2.4.0 | Client-side throttling and safe retries |
| Scheduling | Spring `@Scheduled` + ShedLock (JDBC provider) | 7.12.0 | One runner across instances |
| Database | PostgreSQL 16 + TimescaleDB, Flyway migrations, Spring JDBC | TimescaleDB 2.17.2 | Relational core plus time-series candles |
| Cache | Redis via Spring Data Redis | Redis 7.4 | Latest prices with expiry, shared across instances |
| Frontend | React, TypeScript, Vite, Tailwind CSS, TanStack Query, Lightweight Charts | React 19, Query 5, Charts 5 | Fast dashboard; canvas charts built for financial data |
| Frontend quality | oxlint, Prettier, Vitest, Testing Library | see `frontend/package.json` | Fast lint and tests |
| Backend quality | Spotless (google-java-format), `-Werror`, JUnit 5, Mockito, WireMock, Testcontainers | Spotless 8.12, WireMock 3.13 | Consistent code; tests at every level |
| Indicators | ta4j (`DoubleNumFactory`) | 0.22.6 (0.22.7+ needs Java 25) | Mature, tested indicator library (ADR-0016) |
| AI | Anthropic Java SDK (`com.anthropic:anthropic-java`), structured output | 3.17.0, model `claude-opus-5-5` | Typed schema-validated verdicts, retries and timeouts built in (ADR-0016) |
| CI | GitHub Actions | - | Free for this repository |

# Repository and build structure

```text
tradepilot-ai/
├── backend/                  Gradle multi-module build (IntelliJ)
│   ├── app/                  Boot entry point, application.yml, Flyway
│   ├── modules/
│   │   ├── common/           domain records, ports, exceptions
│   │   ├── exchange-delta/   Delta REST + WebSocket adapter
│   │   ├── marketdata/       candles, close events, live prices
│   │   ├── api/              REST + SSE controllers
│   │   └── user (auth built); analysis, signal, tracker, risk,
│   │       execution, reconciliation, journal (Phase 2);
│   │       context (Phase 2-3), backtest (3), notification (4)
│   ├── buildSrc/             tradepilot.java-conventions plugin
│   └── gradle/               libs.versions.toml (library versions)
├── frontend/                 React + TypeScript app (VS Code)
├── docs/
│   ├── adr/                  architecture decision records
│   ├── design/               these Word documents and sources
│   ├── learning/             per-phase learning notes
│   └── setup/                credentials and setup guides
├── docker-compose.yml        local Postgres + Redis (+ .env.example)
└── .github/workflows/        backend and frontend CI
```

**Convention plugin.** `buildSrc/src/main/kotlin/tradepilot.java-conventions.gradle.kts` applies to every module: Java 21 toolchain, the Spring Boot BOM for versions, `-Werror` and `-Xlint`, Spotless formatting, and JUnit 5. A module's own `build.gradle.kts` lists only its dependencies.

**Module dependency rule.** Modules depend on `common` with `api(...)` and on another module only where the HLD allows it (today `api` → `marketdata`). Gradle makes a forbidden import a compile error.

# Coding standards

| Topic | Rule |
|---|---|
| Comments | Every class and public method has Javadoc that says what it does and why; every entity/table has a comment on why it exists. |
| Data types | Records for DTOs and events; `BigDecimal` for prices and money; `Instant` in UTC; `Clock` injected, never `Instant.now()`. |
| Wiring | Constructor injection only. Our own classes are Spring stereotypes (`@Service`, `@Repository`, `@Component`, `@RestController`) found by component scanning; `@Bean` methods only for third-party objects that need configuring (clock, JWT encoder/decoder, password encoder, security filter chain, ShedLock). Feature switches are composed annotations such as `@ConditionalOnLivePricesEnabled`. See ADR-0013. |
| Layers | No business logic in controllers. Exchange JSON shapes never leave the adapter. |
| Logging | SLF4J. DEBUG for detail, INFO for business milestones, WARN for recoverable problems, ERROR when someone must act. Never log secrets. A `correlationId` (MDC) ties together one flow. |
| Formatting | google-java-format via Spotless; CI fails on unformatted code. |
| Commits | Small, Conventional Commits (`feat:`, `fix:`, `docs:` ...), each pull request reviewed and merged by Naveen. |
| Decisions | Significant choices get an ADR in `docs/adr/`. |

# Module design: `common`

The shared core every module depends on. It has no Spring dependency.

## Domain records

| Type | Purpose |
|---|---|
| `Instrument` | Contract specification: exchange id, symbol, contract type, tick size, contract value, tradable flag |
| `Ticker` | Latest market snapshot of one symbol: last and mark price, best bid/ask, volume, time |
| `Candle` | One OHLCV bar: symbol, timeframe, open time, open, high, low, close, volume |
| `Timeframe` | Supported candle intervals (1m up to 4h and longer) with their duration and boundary maths |
| `OrderRequest`, `OrderSide`, `OrderType` | A validated request to place an order |
| `ExchangeOrder`, `OrderState` | An order as the exchange reports it |
| `DerivativesStats` | Funding rate (%), open interest (contracts and USD), 6-hour OI change, mark price (Phase 2a) |
| `Direction` | `LONG` or `SHORT`, with entry side, exit side and sign (Phase 2a) |

## Ports

![Exchange ports and the Delta adapter](../diagrams/08-exchange-ports.png){width=100%}

| Port | Style | Methods |
|---|---|---|
| `ExchangeGateway` | Request / response (pull) | `exchangeId()`, `getInstrument`, `getTicker`, `getCandles`, `getDerivativesStats`, `placeOrder`, `cancelOrder` |
| `MarketDataStream` | Subscription (push) | `exchangeId()`, `start(symbols, listener)`, `stop()`, `state()` |
| `MarketDataListener` | Callback implemented by the consumer | `onTicker(Ticker)`, `onStateChanged(StreamState)` |

## Exceptions

| Exception | Meaning | Caller's reaction |
|---|---|---|
| `ExchangeException` | Base type; carries an error code and whether a retry may help | Log and decide by `retryable` |
| `ExchangeRateLimitedException` | HTTP 429 or client-side limit reached; carries the wait time | Back off and retry later |
| `ExchangeAuthException` | HTTP 401/403: bad key, signature, clock skew or IP not whitelisted | Do not retry; alert |
| `ExchangeRejectedException` | The exchange refused the request (for example invalid order) | Do not retry; record the reason |

# Module design: `exchange-delta`

The only module that knows Delta Exchange. It implements both ports.

## REST path

| Class | Responsibility |
|---|---|
| `DeltaExchangeGateway` | Implements `ExchangeGateway`: API semantics such as paging candle history, caching instrument specs, mapping |
| `DeltaRestClient` | Transport: builds requests, signs private calls, unwraps Delta's `{success, result}` envelope, rate limits, retries, translates HTTP errors into the exceptions above |
| `DeltaSigner` | HMAC-SHA256 signature over `method + timestamp + path + query + body`; sent as `api-key`, `timestamp`, `signature` headers |
| `DeltaMapper` | Converts Delta DTOs (`dto` package) into domain records; DTOs never leave the module |
| `DeltaProperties`, `DeltaCredentials` | Typed configuration (`tradepilot.exchange.delta.*`) and keys from environment variables |

**Retry policy.** GET and DELETE are retried (up to 3 attempts) on retryable failures: I/O errors, 429 and 5xx. POST (order placement) is never retried inside the adapter, because a timeout does not prove the order failed; safe retries come later through deterministic client order ids and reconciliation.

**Rate limit.** A Resilience4j rate limiter allows 10 requests per second per process; if no permit is available the call fails fast with `ExchangeRateLimitedException`.

## WebSocket path (Phase 1)

| Class | Responsibility |
|---|---|
| `DeltaWebSocketStream` | Implements `MarketDataStream`: connects, enables Delta's heartbeat, subscribes to the full ticker, best bid/ask and trades channels one at a time, runs the watchdog and reconnects |
| `ChannelSubscriptionPlan` | Probes channel names one per message with fallbacks (`v2/ticker`/`ticker`, `ob_l1`/`l1_orderbook`/`l2_orderbook`/`mark_price`, `trades`/`all_trades`); the stream then reconnects and subscribes only accepted names in one message, and a data watchdog reconnects if prices stop while heartbeats continue (ADR-0021 amendments) |
| `TickerAssembler` | Merges the fast channels onto the last full ticker per symbol; an older snapshot never rolls a fresher bid, ask or last price back (ADR-0021) |
| `DeltaWsCodec` | The wire protocol as pure functions: builds subscribe and heartbeat messages, decodes frames into the sealed interface `DeltaWsMessage` |
| `ReconnectBackoff` | Exponential backoff (1 s doubling to 30 s) with "equal jitter" |
| `WebSocketConnector` | Small seam around the JDK client so tests can supply a fake connection |
| `DeltaWebSocketProperties` | `url`, `heartbeat-timeout` (35 s), `initial-backoff`, `max-backoff` |

![Stream state machine](../diagrams/09-websocket-states.png){width=60%}

**Why a generation counter.** Each connection gets a number. A late "closed" callback from connection 3 arriving while connection 4 is healthy is ignored, which prevents reconnect storms.

**Back-pressure.** The JDK WebSocket delivers the next frame only after `request(1)`, called after each message is handled, so a slow consumer slows the socket instead of filling memory.

# Module design: `marketdata`

## Candles (Phase 0)

| Class | Responsibility |
|---|---|
| `CandleIngestor` | Fetches candles for a range through `ExchangeGateway`, keeps only closed ones and upserts them |
| `CandleCloseWatcher` | Scheduled every `poll-interval` (15 s) under a ShedLock lock: for each symbol in `symbols`, computes the newest candle that should have closed, backfills any gap, publishes `CandleClosedEvent` for the fresh close only. One failing symbol never blocks the others; older history is topped up once per symbol |
| `CandleRepository` / `JdbcCandleRepository` | Port and JDBC implementation; `upsertAll` uses `INSERT ... ON CONFLICT` on the primary key |
| `InstrumentCatalog` | Contract specifications (tick size) of the followed symbols, cached for an hour (Phase 2a) |
| `CandleQueryService` | Chart candles: the stored timeframe from the database, other timeframes from the exchange with a 30-second cache, at most 1,000 bars (Phase 2a) |
| `MarketDataProperties`, `@ConditionalOnMarketDataEnabled` | `tradepilot.marketdata.*` settings and the switch that turns the module's components on or off |

On startup the watcher backfills `backfill-days` (90) of history per symbol, so the first analysis has enough data.

## Live prices (Phase 1)

| Class | Responsibility |
|---|---|
| `LivePriceService` | Implements `MarketDataListener`: saves each tick to the store, publishes `TickerUpdatedEvent`, tracks feed status, answers queries, flags stale prices; seeds from REST at startup |
| `LatestPriceStore` / `RedisLatestPriceStore` | Port and Redis implementation: key `tradepilot:ticker:<SYMBOL>`, JSON value, `PX` expiry of `cache-ttl` (10 min) |
| `LivePriceFeed` | `SmartLifecycle`: seeds prices on a virtual thread, then starts the stream after all beans exist, and stops it cleanly on shutdown |
| `LivePrice`, `PriceFeedStatus`, events | Read model with `stale` flag; `TickerUpdatedEvent`, `PriceFeedStatusChangedEvent` |

A price older than `stale-after` (30 s) is marked `stale` for every reader, and a trading decision must never use a stale price.

# Module design: `context` (Phase 2a, news Phase 3b)

| Class | Responsibility |
|---|---|
| `MarketContextService` | `derivatives(symbol)`: funding rate and open interest of the real market from `RealMarketStatsSource` (ADR-0169), cached for one minute; an error returns empty so a decision runs without them instead of failing |

| `MarketContextService.news(symbol)` | The news for one instrument from memory; never fails (an error means no news) |
| `http.ContextHttp` | JDK `HttpClient` GET with a 10 s timeout for every feed; errors name the host only, never a query or key |
| `news.NewsService` | Reads the RSS/Atom feeds every 10 minutes (`FeedParser`, XXE-safe), keeps each feed's last good list, matches headlines to instruments by whole-word keywords, drops ones older than 12 hours, de-duplicates, newest 8; adds Fear and Greed and high-impact events in the next 6 hours (Phase 3b, ADR-0028) |
| `sentiment.FearGreedService` | alternative.me Fear and Greed Index, hourly, for the configured instruments (BTC) |
| `calendar.feed.CalendarFeedSync` | financecalendar.com high-impact events: skips while the last sync (in the database) is younger than 12 hours, one call per country per week (next week too from Friday), upserts through `EventCalendar.syncFeed`, which never changes events less than 2 hours away |

# Module design: `analysis` (Phase 2a)

| Package | Classes | Responsibility |
|---|---|---|
| `indicator` | `IndicatorCalculator`, `IndicatorSeries`, `IndicatorSnapshot`, `IndicatorSettings` | ta4j series from stored candles; EMA 20/50/200, RSI 14, MACD 12/26/9, ADX 14 with +DI/-DI, ATR 14, Bollinger 20/2 (bandwidth, %B), volume SMA 20, swing high/low; ATR and bandwidth percentiles over 90 days. Needs at least `min-bars` (300) candles |
| `regime` | `RegimeClassifier`, `MarketRegime`, `RegimeAssessment`, `RegimeSettings` | Labels each candle `TRENDING_UP`, `TRENDING_DOWN`, `RANGING` or `CHAOTIC` from ADX, EMA slope, band width and ATR percentile. Replays the last 48 bars with hysteresis, and keeps a cooldown after chaos, so the label does not flicker |
| `judge` | `SetupJudge` (port), `SetupRequest`, `SetupJudgement`, sealed `JudgeResult` (`Judged` / `Unavailable`), `AiCallInfo` | What the AI is asked and what it may answer: take or skip, side, setup kind, conviction 1-5, invalidation level, reasons. It never sends prices for entry, stop or size |
| `judge.claude` | `ClaudeSetupJudge`, `SetupPromptBuilder`, `ClaudeVerdict`, `ClaudeSettings`, `DailyCallBudget` | Claude adapter: fixed system prompt (`setup-judge-v2`; v2 adds a jargon-free `summary`, ADR-0020), deterministic user message, structured output validated against the `ClaudeVerdict` schema, daily call budget. Every failure becomes an `Unavailable` code (`AI_DISABLED`, `AI_BUDGET_EXHAUSTED`, `AI_RATE_LIMITED`, `AI_AUTH_FAILED`, `AI_UNREACHABLE`, `AI_INVALID_OUTPUT`, `AI_REFUSED`, `AI_ERROR`) |

# Module design: `signal` (Phase 2a)

| Class | Responsibility |
|---|---|
| `DecisionPipeline` | `@Async` listener for `CandleClosedEvent`: candles, indicators, regime, context, judge, levels, size, store, then publish `DecisionRecordedEvent` and `SignalCreatedEvent` after the commit. Skips a candle already decided |
| `SetupEvaluator` | Pure rules: stay out when `CHAOTIC`, require conviction of at least `min-conviction`, compute levels, require reward-to-risk of at least `min-reward-to-risk`; returns a sealed `Evaluation` (signal or skip with `SkipReason`) |
| `LevelCalculator`, `TradeLevels` | Stop beyond the swing level by 0.25 ATR, clamped to 1-3 ATR from entry; targets at 1R, 2R, 3R; reward-to-risk to the opposing swing level; every price rounded to the tick size |
| `DecisionRepository` / `JdbcDecisionRepository` | Stores `analysis_run` and `signal` in one transaction; JSONB for indicators and reasons; recent decisions for AI Insights |
| `SignalSettings` | `tradepilot.signal.*`; refuses risk above 1% or leverage above 5x at startup |

The `risk` module adds `PositionSizer` (fixed-fractional: `risk-pct` of equity at risk, leverage capped, contracts rounded down). Until accounts trade (2c), the size is shown for `reference-equity`.

**Orders go to Delta immediately (2c).** `SignalCreatedEvent` documents the rule that the execution module handles it straight away and sends one bracket order (entry with stop-loss and take-profit on the exchange), never a local queue.

# Module design: `tracker` (Phase 2a)

| Class | Responsibility |
|---|---|
| `PaperTradeRules` | Pure rules (ADR-0019): limit entry within `entry-window-bars`, else `EXPIRED`; `STOPPED` at -1R; targets 1-2 recorded, target 3 closes as `TARGET_HIT`; `TIMED_OUT` after `max-hold-bars`; MFE/MAE in R; candle replay tests the adverse extreme first |
| `SignalTracker` | `@ConditionalOnLivePricesEnabled`. Loads open signals at startup and replays stored candles since their last step; follows new signals from `SignalCreatedEvent`; applies each `TickerUpdatedEvent` in memory and writes only on a state change |
| `SignalTrackingRepository` / `JdbcSignalTrackingRepository` | Open signals keyed by decision id; state on `signal` and steps in `signal_event` in one transaction; steps for AI Insights |
| `TrackedSignal`, `SignalEvent`, `TrackerSettings` | Immutable state, one step, `tradepilot.tracker.*` |

# Module design: `risk.discipline` (Phase 2b)

| Class | Responsibility |
|---|---|
| `DisciplineSetting`, `DisciplineSettings` | Every limit as an enum constant (default, min, max, whole number or not, which direction is stricter); validation and "is this a tightening?" come from the enum. `DisciplineSettings` is an `EnumMap` record with typed getters |
| `DisciplineEngine` | `evaluate(user)`: computes the state (`KILLED` > `LOCKED_FOR_DAY` > `PAUSED` > `BLACKOUT` > `COOLDOWN` > `ACTIVE`), reasons and meters from the `TradeLedger` port, the calendar, the latency watchdog and stored sticky events. Applies due pending changes on read. `@Scheduled` pass every 15 s logs each state change once (compare-and-set on `last_state`) |
| `PreTradeGate` | `check(PreTradeRequest)`: collects every veto (`VetoCode`: state, `ALREADY_IN_TRADE`, `MAX_OPEN_POSITIONS`, `LOW_SCORE`, `STALE_DECISION`, `NO_LIVE_PRICE`) and the allowed risk (risk per trade, hard cap 1%, never above the last losing trade's risk). No override parameter |
| `DisciplineSettingsService` | Tighten now, loosen at the next reset (`pending_setting_change`); returns `SettingsChangeResult` (applied vs scheduled) |
| `KillSwitch` | Marks `KILLED`, closes positions with reduce-only market orders, cancels open orders, closes again if anything was cancelled; returns `KillSummary`; idempotent. `requestResume` schedules the end for the next reset |
| `DailyReset`, `DisciplineProperties` | Next 00:00 in `reset-zone`; `tradepilot.discipline.*` |
| `DisciplineRepository` / `JdbcDisciplineRepository` | Profiles, pending changes and the append-only `discipline_event` log |

# Module design: `execution` (Phase 2b part)

| Class | Responsibility |
|---|---|
| `PreTradeCheckRunner` | Listens for `SignalCreatedEvent`; for every account runs `PreTradeGate` with the live price age and the decision age, and stores a `pre_trade_check`. In 2c the same flow places the bracket order |
| `PaperTradeLedger` | `TradeLedger` adapter until real fills exist: allowed checks joined with their tracked signal; P&L = result in R x reference equity x allowed risk |
| `PreTradeCheckRepository` / `JdbcPreTradeCheckRepository` | One row per (decision, user); recent checks for the Autopilot page |

# Module design: `execution` and `reconciliation` (Phase 2c, ADR-0024)

| Class | Responsibility |
|---|---|
| `TradingMode`, `TradingAccountService` | `PAPER` (default) or `EXCHANGE` per account (`trading_account`), switched at once; exchange needs a key, a testnet (unless `tradepilot.trading.live-enabled`) and no other account on the key |
| `BracketOrderPlacer` | Saves the `trade` (`PLACING`, client id `tp-<check id>`), last checks (key, testnet, live price not past stop or target), sizes from the wallet (`PositionSizer`), sets leverage, sends a limit entry with stop-loss and take-profit; records `WAITING_FOR_ENTRY`, `OPEN`, `REJECTED` or `UNCONFIRMED` with an audit event per step |
| `LivePriceBook`, `WalletEquity` | Newest mark price per instrument from `TickerUpdatedEvent`; wallet balance cached 30 s |
| `ManagedTrade`, `TradeRepository` / `JdbcTradeRepository` | The `trade` record (immutable, with withers) and its `trade_event` audit log |
| `PaperTradeLedger`, `ExchangeTradeLedger`, `AutopilotTradeLedger` | Paper checks and real trades each counted once; the `@Primary` composite adds them up; equity from the wallet in exchange mode |
| `TradeReconciler` | Every 20 s: resolves lost answers by client id, fills, expiries (cancel after one candle), closes with exit price, fees and reason from the order history; detects unknown positions, size differences, missing exchange stops |
| `ReconciliationStatus` | Implements the `risk` port `ExchangeSyncStatus`; the engine shows a mismatch as `PAUSED` |

# Module design: `execution.manager` (Phase 2c part 2, ADR-0026)

| Class | Responsibility |
|---|---|
| `TradeManager` | Every 2 s, for each open real trade under `TradeLock`: target 1 (1R) reached on the mark price takes half off with a reduce-only market order (`tm1-<trade>`) and moves the stop to entry + 0.1 %; after that, at each close of a candle of the signal's size, trails the stop 2 ATR behind the best price; closes at market (`tmx-<trade>`) on the time stop (24 candles without target 1), an opposite signal, or a close by hand. Listeners only note candle closes and signals |
| `StopRules` | Pure price rules: reached, better, break-even and trailing stops rounded to the tick, `tightens` (stops never loosen), `safeDistance` (a moved stop stays 0.25 ATR from the price) |
| `TradeManagement`, `TradeManagementRepository` / `JdbcTradeManagementRepository` | The `trade_management` row per open trade (stage, stop now, contracts open and taken off, best price, time-stop deadline, pending order); seeded from the signal (target 1, candle size, `atr14`) |
| `TradeLock` (`execution.trade`) | One fair lock shared by a reconciliation pass and each manager action, so a partial exit never shows up as a size mismatch |
| `TradeReconciler` (changes) | Compares Delta's size with the contracts still open; averages every exit fill; takes the reason from the last exit, refined by the manager (`TIME_STOP`, `EARLY_EXIT`, `MANUAL`, `BREAK_EVEN`, `TRAILING_STOP`) |
| `ResultChecker`, `FillAudit` | Check each closed trade once more against Delta's own fills, 20 every 5 minutes; a wrong result is corrected only when the fills prove it, and the old one stays in the trade's history as `RESULT_CORRECTED` (ADR-0154) |
| `StopRestorer` | Called by `TradeReconciler` on each pass: puts a stop-loss that is missing on Delta back as a reduce-only stop order (`tps-<trade>-<n>`), cancels it when its trade ends, replaces it after a partial exit; closes the trade when the price is already past the stop (ADR-0155) |

# Module design: `backtest` (Phase 3a, ADR-0027)

| Class | Responsibility |
|---|---|
| `BacktestEngine` (`backtest.engine`) | The replay. At each signal candle close: an idea from code rules (trend direction when the regime is trending) or from the AI's recorded signal; `DisciplineRules` (news blackout, daily loss, trades per day, break after losses), `SetupEvaluator` (counter-trend, reward-to-risk) and `PositionSizer` on the simulated balance; a limit entry at the close that waits one candle. On each finest stored candle: stop first, then take-profit (target 3), then target 1 (half off, stop to break-even with `StopRules`), best price, time stop. At candle closes: trailing stop and early exit on an opposite idea |
| `FeeModel` | Maker fee on the entry, taker fee on every exit, GST on the fee, ticks of slippage on taker exits |
| `BacktestMetrics`, `BacktestTrade`, `BacktestResult`, `EquityPoint` | Trades, the balance after each, ideas seen, ideas skipped by reason, entries not filled; win rate, net profit after fees, return, maximum drawdown, profit factor, average R, longest losing streak, exits by reason |
| `StrategyConfig`, `StrategyOverrides` (`backtest.strategy`) | Every rule that decides a trade as one value with a 16-hex `fingerprint()`; built from the live settings and the account's discipline limits, with optional "what if" changes (risk, reward-to-risk, partial share, trailing distance, time stop, trades per day, daily loss) |
| `StrategyVersionRepository` / `JdbcStrategyVersionRepository` | One `strategy_version` row per fingerprint (`INSERT ... ON CONFLICT DO NOTHING`, then read) |
| `BacktestService`, `BacktestRunRepository` / `JdbcBacktestRunRepository` | Validates the request, loads signal candles plus 300 for warm-up, the finest candles, recorded signals and high-impact events; one run at a time; saves the run and keeps the newest 50 per account |
| `DisciplineRules` (`risk.discipline`) | The discipline counting rules as pure functions, shared by `DisciplineEngine`, `PreTradeGate` and the backtest |

`IndicatorSeries` caches each bar's snapshot and the ATR% and band-width arrays the percentile ranks read, so a 90-day replay of 15-minute candles takes well under a second.

# Module design: trade sources since December (ADR-0130 to ADR-0153)

Every source stores a `Decision` and publishes `SignalCreatedEvent`. From there one path is shared: `PreTradeCheckRunner` (under `EntryLock`) → `PreTradeGate` → `BracketOrderPlacer` → `TradeManager` and `TradeReconciler`.

| Package | Class | Responsibility |
|---|---|---|
| `marketdata` | `CandleCloseWatcher` | Stores every size first, then announces the closes, shortest candle first. A close seen more than 90 s late carries `late`, and no listener starts a trade from it (ADR-0081) |
| `signal.pipeline` | `DecisionPipeline`, `MarketHours` | The AI's own reads and code setups; weekend and holiday pauses |
| `signal.adopted` | `AdoptedStrategyRunner`, `StrategyTrades` | Checks up to three places per market on each strategy's own candle size (ADR-0136). Stores `MARKET_TAKEN` when a trade runs there and `ON_TRIAL` while a new strategy practises. The AI is asked only on the real account (ADR-0143) |
| `backtest.research.adopt` | `StrategyTrialService` | Works out the practice trades every hour from real candles, and ends the trial after 3 days unless they lost 2R or more (ADR-0148) |
| `signal.multiday` | `MultiDayBreakouts`, `MultiDayRule` | The multi-day trend rule on 1 hour candles, testnet only (ADR-0145) |
| `signal.hours` | `HourPlan`, `HourTrader`, `HourPractice` | Rules at a fixed New York time: gold at the nightly pause with testnet orders, two Bitcoin rules in practice; `GET/PUT /api/v1/autopilot/hour-trades` (ADR-0209) |
| `signal.forming`, `StrategyProbe` (`signal.adopted`) | `FormingTrades`, `FormingTrade` | The next start price, stop and target of the trend rule and every strategy in use, found by asking the live rule with the running candle closed on paper; looks only (ADR-0210) |
| `signal.rangetrial` | `RangeTrial`, `RangeTrialRule` | The sideways trial on 15 minute candles, one contract, parks itself at -3R (ADR-0146). `execution.manager.TrialMakesWay` ends its trade when another one is ready on its market (ADR-0173) |
| `signal.newsmove` | `NewsMoveTrader`, `NewsMoveRule` | Gold's first move after big news, on a timer thread of its own; passes only the news pause (ADR-0168) |
| `signal.tradeopinion` | `TradeOpinionService`, `TradeOpinionFacts` | Asks the AI for its opinion on running trades a fixed rule took without it. Writes only to `trade_opinion`, which nothing that trades reads (ADR-0175) |
| `signal.ailed` | `ReadyTradeFirer`, `StrategiesLead` | Enters the AI's waiting trades when the price reaches them; slows the AI's own reads on markets with a strategy in use (ADR-0144) |
| `signal.ailed`, `notification` | `ReadyTradeNearWatcher`, `ReadyNearAlert` | The phone heads-up near a waiting trade; nothing that trades listens to it (ADR-0152) |
| `backtest` | `LuckTest` | Compares every combination a search tries with 1,000 worlds without skill (`BEATS_LUCK`, ADR-0150) |
| `signal.reentry` | `ReEntryWatcher`, `JdbcStopOuts` | One second try after a wick took a stop, with the stop moved back to the real market's prices (ADR-0060) |
| `signal.mylevels` | `UserLevelWatcher` | The trader's chart levels, checked on the real market's price (ADR-0111) |
| `execution.autopilot` | `RealMarketFrame` | Keeps the shift between the testnet and the real price per trade, and puts Delta's own stop a little further out (ADR-0113) |
| `risk.results` | `ResultsSizeRule` | Half size for a market and trade type that lost lately (ADR-0138) |

How a trade ends is stored as its exit plan (`trade_management.exit_plan`): `STANDARD` takes parts at targets 1 and 2 and then trails; `FIXED` and `FIXED_BREAK_EVEN` follow an adopted strategy as tested; `MULTI_DAY` leaves stop and target where they are, also over a weekend; `RANGE_TRIAL` closes after 24 hours.

**Which exits belong to a trade.** When a position is flat, `TradeReconciler` adds up the closing fills in Delta's order history. An order counts only when Delta received it after the trade's own entry and it was not sent for another trade, so a market taken again within a minute cannot mix two results.

# Module design: `marketdata.health` and `signal.checklist` (Phase 2b)

| Class | Responsibility |
|---|---|
| `LatencyWatchdog` | Feed lag from every `TickerUpdatedEvent` (timer `tradepilot.feed.lag`); `HEALTHY` or `DEGRADED` when p95 lag over the window > `max-lag-p95`, no tick for `max-silence`, exchange time ahead of ours by > `max-clock-ahead`, or too many slow order acks per hour; healthy again only after `recover-after`; publishes `FeedHealthChangedEvent` |
| `ChecklistScorer` | Nine weighted checks (trend 20, reward-to-risk 15, AI conviction 15, volume, RSI room, funding, open interest, event clear 10 each, news n/a until Phase 3); score = passed weight / applicable weight x 100, rounded down |
| `NewsStories` (`context.stories`), `ClosedMarketNews`, `WorldPrices`, `ClosedMarketSource` (`context.closed`) | Big stories, found by counting publishers, for Home and every AI read; what other markets did while one was shut. `GoldClosed` (`signal`) and `IndexesClosed` (`indexes`) tell which markets are shut (ADR-0212) |
| `WeekCalendarStore` (`context.alerts`), `NewsImpactService`, `NewsKind` (`context.impact`) | This week's Forex Factory releases into `economic_event` without a key; HIGH, which pauses new trades, only for news that was a big mover in the past or was never measured and is marked high. The past moves are two files in the module's resources, made by `tools/news-impact` (ADR-0167) |
| `EventCalendar` / `JdbcEventCalendar` (`context.calendar`) | Manual economic events; the port an automatic provider implements in Phase 3 |

# Module design: `api`

All endpoints are under `/api/v1` and return RFC 7807 problem details on error (`spring.mvc.problemdetails.enabled`).

## Market endpoints (Phase 1)

| Method | Path | Returns |
|---|---|---|
| GET | `/api/v1/market/tickers` | Latest price of every followed symbol (`TickerView` list) |
| GET | `/api/v1/market/tickers/{symbol}` | Latest price of one symbol; 404 problem if unknown |
| GET | `/api/v1/market/status` | Feed status (`FeedStatusView`): stream state and last update |
| GET | `/api/v1/market/stream` | `text/event-stream`: `status` and `ticker` events |

## Market data and AI Insights endpoints (Phase 2a)

| Method | Path | Access | Returns |
|---|---|---|---|
| GET | `/api/v1/market/instruments` | Public | Followed instruments with tick size and contract value |
| GET | `/api/v1/market/candles/{symbol}?timeframe=1h&limit=300` | Public | Chart candles (time in Unix seconds, prices as strings); timeframes 5m, 15m, 1h, 4h, 1d |
| GET | `/api/v1/market/context/{symbol}` | Public | Funding rate and open interest |
| GET | `/api/v1/market/news/{symbol}` | Public | Headlines, Fear and Greed (with attribution) and upcoming high-impact events: what the AI gets now (Phase 3b) |
| GET | `/api/v1/insights/decisions?symbol=&outcome=&from=&to=&limit=` | Signed in | Recent decisions, newest first (limit at most 500), optionally only those made from `from` until just before `to` (ADR-0117) |
| GET | `/api/v1/insights/decisions/{id}` | Signed in | One decision with indicators, AI reasons, cost, the trade plan with its paper-trade state, the tracker steps and (from 3b) the news the AI was shown |

## Signal settings endpoints (Phase 2c, ADR-0025)

All need a signed-in user.

| Method | Path | Returns |
|---|---|---|
| GET | `/api/v1/signals/timeframes` | Each instrument's signal candle size (`15m`, `1h`, `4h`; `chosen` false while the default applies), AI calls a full day needs, today's AI spend, cost per call and the day's cost estimate against the dollar cap |
| PUT | `/api/v1/signals/timeframes/{symbol}` | Body `{"timeframe":"15m"}`; applies from the next close of that size; `400` for an unknown instrument or size |
| GET | `/api/v1/signals/target-check?symbol=&points=` | How often past trend setups (per candle size) and the AI's real signals reached `points` before the stop over 90 days; replay of stored candles, no AI call, cached 15 minutes. `points` defaults to the configured target (BTC 200, gold 8) |

## Backtest endpoints (Phase 3a, ADR-0027)

All need a signed-in user. A backtest never calls the AI and never changes a live setting.

| Method | Path | Returns |
|---|---|---|
| POST | `/api/v1/backtests` | Body `{"symbol","timeframe"?,"days"?,"source"?:"CODE_RULES"|"RECORDED_AI","startingEquity"?,"overrides"?}`; runs and stores the backtest; `201` with summary, every trade, the balance curve, skipped ideas and the rules used; `400` bad input, `409` another run is busy, `422` too few candles stored |
| GET | `/api/v1/backtests?limit=` | Past runs, newest first, without trades (1-100, default 20) |
| GET | `/api/v1/backtests/{id}` | One run with trades and its strategy version; `404` if not the caller's |
| GET | `/api/v1/backtests/live-strategy` | The rules a backtest uses now (starting point for "what if") |
| GET | `/api/v1/strategy-versions` | Every distinct rule set, newest first |

## Autopilot, discipline and calendar endpoints (Phase 2b)

All need a signed-in user.

| Method | Path | Returns |
|---|---|---|
| GET | `/api/v1/autopilot/status` | Mode (`PAPER` or `EXCHANGE`), state, reasons, meters (trades, loss, open positions, cooldown), `latency`, next high-impact event, next reset |
| POST | `/api/v1/autopilot/kill` | Kill summary: closed positions, cancelled orders, failures. Safe to press twice |
| POST | `/api/v1/autopilot/resume` | `202` with the time the kill ends (next reset); `409` when not killed |
| GET | `/api/v1/autopilot/checks?from=&to=&limit=` | Recent pre-trade checks with their vetoes and the mode they were made in |
| GET / PUT | `/api/v1/autopilot/mode` | Trading mode and whether exchange orders are possible (with the reason when not); PUT `{"mode":"PAPER"\|"EXCHANGE"}`, `409` with the reason when exchange orders are not possible |
| GET | `/api/v1/autopilot/trades?from=&to=&limit=` | Real trades, newest first; with a range, those that finished in it plus every running one (status, plan, fills, fees, result after fees) |
| GET | `/api/v1/autopilot/trades/{id}` | One trade with its audit log; `404` for another account's trade. Open trades carry `plan` (stage, stop now, target 1, contracts open and taken off, time-stop deadline) |
| POST | `/api/v1/autopilot/trades/{id}/close` | Close by hand: market close of an open trade, or cancel of a waiting entry; `202` with a plain message, `404`, `409` when already finished, `502` when Delta is unreachable |
| GET | `/api/v1/autopilot/exchange` | Live from Delta: wallet balance, positions, open orders including bracket legs; `error` in plain words when unreadable |
| GET / PUT | `/api/v1/discipline` | Settings, limits and pending changes. PUT answers `200` (applied now) or `202` (looser, applies at reset); `400` outside the bounds |
| GET | `/api/v1/calendar/impact` | What each kind of US news did to bitcoin and gold since 2024, in percent (ADR-0167) |
| GET | `/api/v1/calendar/outlook` | Coming jobs and core inflation news: forecast, last number, and what a result on either side usually did (ADR-0210) |
| GET | `/api/v1/market/closed-news?markets=` | Big stories, and for each shut market the moves elsewhere and the likely opening (ADR-0212) |
| GET | `/api/v1/autopilot/forming` | Trades forming now, nearest first (ADR-0210) |
| GET / PUT | `/api/v1/autopilot/news-move` | News trades: the switch, results and what was seen at the newest releases (ADR-0168) |
| GET / POST | `/api/v1/calendar/events` | Upcoming events; add one (title, time, impact) |
| DELETE | `/api/v1/calendar/events/{id}` | Removes an event; `409` while its blackout is running |

## SSE stream protocol

| Aspect | Design |
|---|---|
| On connect | Current `status` event, then a `ticker` event per cached price (snapshot) |
| Live | `ticker` on every price update; `status` when the feed state changes |
| Payload | JSON; prices as strings to keep decimal precision; `stale` flag |
| Keep-alive | Comment line every 15 s so proxies keep the connection open |
| Limits | Stream closes after 30 min (the browser reconnects); at most 100 open streams until authentication exists |
| Threading | One `sse-sender` thread writes to all clients, so a slow browser never blocks the exchange feed |

The full planned API (auth, profile, signals, approvals, positions, orders, journal, admin kill switch) is listed in section 9 of the original TDD and will be added module by module. ADR-0014 adds, in Phase 2: decision SSE events, `GET/PUT /api/v1/discipline` (a looser value returns `202` with the time it applies), `POST /api/v1/autopilot/mode`, `POST /api/v1/autopilot/kill`, `GET /api/v1/autopilot/status` and `GET /api/v1/trades/managed`. ADR-0020 adds to Phase 2b: `checklistScore` and `checklist` (items with `PASS`, `FAIL` or `NA`) on every decision and signal response; `latency` (`p95Ms`, `lastTickAgeMs`, `state`) in `GET /api/v1/autopilot/status`; and a kill switch response that lists cancelled orders, closed positions and failures (`POST /api/v1/autopilot/kill` is idempotent). Phase 3 adds `GET /api/v1/what-if/{week}`. Phase 4 adds `/api/v1/sleep` (start, schedule, status) and the Telegram `/panic` command.

# Frontend design

![Frontend components and data flow](../diagrams/11-frontend.png){width=100%}

| Part | Responsibility |
|---|---|
| `main.tsx`, `App.tsx` | One TanStack Query client, the router and the auth provider; routes per ADR-0011. `/login` is public; everything else sits behind `RequireAuth` inside `AppShell`; pages load lazily |
| `auth/` | `session` keeps the access token in memory and the refresh token in localStorage, refreshes 30 s early and single-flight (ADR-0018); `AuthProvider`/`useAuth` expose the user; `RequireAuth` redirects to `/login` and back |
| `api/` | `http.ts` adds the bearer token, refreshes once after a 401 and signs out if that fails; typed calls for auth, market (tickers, instruments, candles, context) and insights; types mirror the backend views |
| `components/AppShell` | Top bar (TESTNET badge, feed status, user, sign out) and sidebar with the built pages only |
| `components/CandleChart` | TradingView-style chart on Lightweight Charts (ADR-0017): candles, volume pane, EMA 20/50/200, decision markers, entry/stop/target lines, tick-size precision; a live tick updates only the newest bar |
| `hooks/` | `LivePricesProvider` (one SSE stream for the app), `useChartBars` (candle history reloaded every minute plus live ticks), `useInstruments` (tick sizes), `useNow` |
| `lib/` | Pure logic: `priceBook`, `candles` (bars, ticks, EMA), `decisions` (labels, markers, levels), `format` (tick rounding), `feedStatus`, `instruments` |
| `pages/` | Login, Markets (cards + 24 h of 5m candles), Instrument detail (timeframes, indicators, decisions, funding and OI), AI Insights (list and decision detail) |
| Phase 2b additions | `api/autopilotApi.ts` (status, kill, resume, checks, discipline, calendar); `hooks/useAutopilotStatus` (one 5 s poll shared by the top bar and the page); `AutopilotStatusPill` and `KillSwitchButton` (confirm dialog, then the kill summary) in the top bar; `pages/AutopilotPage` ("Can it trade right now?", today's meters, price feed, recent checks); `pages/DisciplineSettingsPage` (limits with "applies now" or "applies at 00:00 IST", Big news calendar); `ScoreBadge` and `ChecklistPanel` on AI Insights; all wording in `lib/discipline.ts` |

The pages planned next, their routes and wireframes are in `TradePilot-UI-Sitemap-Wireframes.docx`.

In development, Vite (port 5173) proxies `/api` to the backend on port 8080, so the browser sees one origin and no CORS configuration is needed.

# Database design

| Migration | Table | Why the table exists |
|---|---|---|
| `V1__create_candle.sql` | `candle` (TimescaleDB hypertable, 30-day chunks) | Stores closed OHLCV candles so analysis can read history without calling the exchange, and so gaps can be detected and backfilled. Primary key (symbol, timeframe, open_time) makes ingestion idempotent; a check keeps `high >= low`. |
| `V2__create_shedlock.sql` | `shedlock` | Holds the lock that guarantees a scheduled job (the candle watcher) runs on one instance at a time. |
| `V3__comment_existing_tables.sql`, `V4__create_app_user_and_refresh_token.sql` | `app_user`, `refresh_token` | Accounts and rotating refresh tokens (security baseline). |
| `V5__create_analysis_run_and_signal.sql` | `analysis_run` | One row per symbol, timeframe and closed candle: regime, indicator snapshot (JSONB), AI verdict, cost and model, outcome and skip reason. The unique key on (symbol, timeframe, candle_open_time) makes a replayed candle a no-op. Explains every decision. |
| | `signal` | A taken setup with code-computed entry, stop, three targets, reward-to-risk and size; one per `analysis_run`. The input to the tracker (2a) and execution (2c). |
| `V6__signal_tracking.sql` | `signal` (columns), `signal_event` | Tracking state on `signal` (best target, activation and close time, exit, result and MFE/MAE in R, status check) and an append-only history of every paper-trade step with its price source (live or candle replay). |
| `V7__create_economic_event.sql` | `economic_event` | High-impact news times that start an event blackout; manual in 2b, filled by a provider in Phase 3. |
| `V8__signal_checklist_score.sql` | `signal` (columns) | `checklist_score` and the checklist items (JSONB), so the score shown is the score the gate used. |
| `V9__create_discipline_tables.sql` | `discipline_profile`, `pending_setting_change`, `discipline_event` | Each account's limits (with CHECK caps the code cannot exceed), loosenings waiting for the reset (one per setting), and an append-only log of every trip, veto, change, kill and resume. |
| `V10__create_pre_trade_check.sql` | `pre_trade_check` | The gate's verdict for each signal and account: allowed, state, vetoes (JSONB) and allowed risk. Explains why a signal was or was not taken, and feeds the paper ledger. |
| `V11__create_trade_tables.sql` | `trading_account`, `trade`, `trade_event`, `pre_trade_check.trading_mode` | Each account's mode (one exchange account, partial unique index); every real bracket order with its plan, fills, fees, result and exit reason (unique per check and per client order id); an append-only audit log of every step; the mode each check was made in. |
| `V12__create_signal_timeframe.sql` | `signal_timeframe` | The candle size each instrument's signals use (15m, 1h, 4h), who chose it and when (ADR-0025). |
| `V13__create_trade_management.sql` | `trade_management` | The trade manager's state per open trade: stage, stop on the exchange now, contracts open and taken off, best price, time-stop deadline, an order whose answer is awaited and why it is closing. A table of its own so the manager and reconciliation never overwrite each other. |
| `V14__create_backtest.sql` | `strategy_version`, `backtest_run` | One row per distinct set of trading rules (found by fingerprint), and each backtest with the rules, range, balance, metrics, trades and balance curve it produced, so results of different rules are never mixed up and a run can be reopened instead of re-run (ADR-0027). |
| `V15__news_context_and_calendar_feed.sql` | `economic_event` (columns), `analysis_run.news` | The calendar feed's own event id (unique per source) and last sync time, so syncs update rows and restarts spend no calls; the news shown to the AI for each decision (ADR-0028). |
| V16 | `trading_style` | The trading style chosen per market (ADR-0029). |
| V17 | `research_candle`, `research_history`, `strategy_search`, `adopted_strategy` | Two years of real-market candles kept apart from live ones, the searches run on them, and the strategies in use (ADR-0030). |
| V18, V19 | `signal`, `trade_management`, `adopted_strategy` (columns) | Which strategy made a signal and its exit rules (ADR-0031); parts of a playbook (ADR-0032). |
| V20, V22 | `analysis_run` (columns) | The bigger charts and the price action reading behind a decision (ADR-0033, ADR-0035). |
| V21 | `candle_feed` | Which source filled the stored candles, so a change of source reloads them (ADR-0034). |
| V23 | `discipline_profile`, `pre_trade_check`, `trade` (checks) | Limits the trader sets may go up to 50 (ADR-0038). |
| V24, V34 | `ready_trade` | The AI's waiting trades, kept over a restart; the second try after a stop hunt (ADR-0039, ADR-0060). |
| V25 | `trade_management` (columns) | Target 2 and the second part taken there (ADR-0041). |
| V26, V43 | `daily_review` | The nightly lessons and morning report, and whose private notes taught them (ADR-0043, ADR-0071). |
| V27 | `call_feedback` | Thumbs up or down on the AI's reads (ADR-0046). |
| V28 | `weekend_pause` | The weekend switch (ADR-0048). |
| V29, V44 | `alert_preference`, `alert_cursor`, `alert_delivery_receipt` | Telegram choices, how far the feed was read, and what was delivered (ADR-0050, ADR-0084). |
| V30 | `sleep_mode` | Schedule and "away until" (ADR-0052). |
| V31 | `user_two_factor`, `user_recovery_code` | Two-step sign-in, secret encrypted (ADR-0054). |
| V32 | `trade_note` | The trade journal (ADR-0056). |
| V33 | `exchange_api_key` | Encrypted Delta keys per account (ADR-0057). |
| V35, V75 | `pre_trade_check` (columns) | Setup grade and the share of the size left by recent results (ADR-0064, ADR-0138). |
| V36 | `strategy_health` | The daily check of strategies in use (ADR-0067). |
| V41, V63 | `discipline_profile`, `discipline_event` (columns) | Protecting a good day and Recovery mode (ADR-0072, ADR-0110). |
| V42 | `trade` (unique index) | One live trade per account and market, enforced by the database (ADR-0075). |
| V45 | `strategy_adoption_record` | Who adopted or stopped a strategy and when; rows cannot be changed (ADR-0085). |
| V46 | `learning_proposal` | The trader's ideas from replaying a day; never applied by the app (ADR-0088). |
| V60, V61 | `forward_evidence` | Predictions stored before the result is known, for research (ADR-0102, ADR-0108). |
| V62 | `trading_account`, `trade`, `exchange_api_key` (venue) | Testnet or real account (ADR-0109). |
| V64 | `user_level` | Price levels drawn by the trader (ADR-0111). |
| V65 | `trade.price_shift` | Testnet price minus real price when the order was sent (ADR-0113). |
| V66, V67 | `signal`, `ready_trade`, `trade_management` | Trade type per trade; time stops may be empty (ADR-0114, ADR-0116). |
| V69 | `quiet_market` | Holiday guard, weekend preparation and scalp to swing (ADR-0119 to ADR-0121). |
| V70 | `chart_question` | Questions to the AI and their cost (ADR-0125). |
| V71 | `multi_day_switch` | The switch of the multi-day trades (ADR-0130). |
| V72 | `second_look` | The AI's last check before a waiting trade, and what became of it (ADR-0134). |
| V73 | `trade_review` | What went right and wrong in each closed trade (ADR-0135). |
| V74, V77 | `ai_test`, `ai_test_batch`, `ai_test_answer` | Tests of the AI on past markets and past strategy signals (ADR-0137, ADR-0142). |
| V76 | `ai_read_facts` | Everything the AI was shown at a live read (ADR-0140). |
| V78 | `range_trial_switch` | The switch of the sideways trial (ADR-0146). |
| V79 | `strategy_trial` | The practice time of a new strategy (ADR-0148). |
| V80 | `own_trade_file` | Delta history files the trader uploaded to analyse their own trades (ADR-0160). Never read by trading code. |
| V81 | `news_move_switch`, `news_move_reading` | The switch of the news trades, and gold's first move at each big release with what was done (ADR-0168). |
| V83 | `trade_opinion` | What the AI thinks of a trade a fixed rule took (ADR-0175). |
| V84 | `ai_read_replay` | The exact request sent to the AI for a stored read, kept private to ask it again later (ADR-0185). |
| V85 | `execution_quote` | The market's bid and ask at the moment of a trade event, for private cost reports only (ADR-0187). |
| V88 | `past_day_ai` | The AI's answers about a past day it was asked to trade, and what they cost; counts in the daily AI cap, apart from every trade record (ADR-0200). |
| V89 | `workshop_search`, `workshop_adoption`, `workshop_league_member`, `workshop_league_trade`, `index_candle` | Strategy tools of every account: searches, strategies in use, the league and its trades; and the Nifty, Sensex and VIX candles the free feed forgets (ADR-0201). |
| V90 | `past_day_game` | Finished games on hidden past days: the user's orders and the results of the user, the strategies and the AI (ADR-0203). |
| V91 | `practice_round` | The hidden past day picked for each account and day; its result is the `past_day_game` of that day (ADR-0205). |
| V92 | `hour_trade_switch` | The switch of the gold orders at the nightly pause (ADR-0209). |

**Migration rules.** V37 to V40, V47 to V59 and V68 were never used and must stay unused. Migrations live in `backend/app/src/main/resources/db/migration`, are named `V<n>__<description>.sql`, run automatically at startup through Flyway, and are never edited once merged; a change is a new migration. Every table gets a comment explaining why it exists. Planned tables are listed in the HLD data model.

# Configuration reference

Configuration lives in `backend/app/src/main/resources/application.yml`. Secrets and environment-specific values come only from environment variables (see `.env.example` and `docs/setup/credentials.md`).

| Property | Default | Environment variable |
|---|---|---|
| `spring.datasource.url` / `username` / `password` | local Postgres `tradepilot` | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` |
| `spring.data.redis.host` / `port` | `localhost:6379` | `REDIS_HOST`, `REDIS_PORT` |
| `tradepilot.exchange.delta.base-url` | India testnet REST | `DELTA_BASE_URL` |
| `tradepilot.exchange.delta.api-key` / `api-secret` | empty | `DELTA_API_KEY`, `DELTA_API_SECRET` |
| `tradepilot.exchange.delta.requests-per-second` / `max-attempts` | 10 / 3 | - |
| `tradepilot.exchange.delta.websocket.url` | India testnet socket | `DELTA_WS_URL` |
| `tradepilot.exchange.delta.websocket.top-of-book-channels` / `trade-channels` | `mark_price` / `all_trades,trades` (names the India testnet accepts) | `DELTA_WS_TOP_OF_BOOK_CHANNELS`, `DELTA_WS_TRADE_CHANNELS` |
| `tradepilot.exchange.delta.websocket.heartbeat-timeout`, `initial-backoff`, `max-backoff` | 35 s, 1 s, 30 s | - |
| `tradepilot.marketdata.symbols` / `timeframes` / `backfill-days` / `poll-interval` | BTCUSD,XAUTUSD / 15m,1h,4h / 90 (+300 candles warm-up) / 15 s | - |
| `tradepilot.marketdata.live.symbols` / `cache-ttl` / `stale-after` | same as `marketdata.symbols` / 10 min / 30 s | - |
| `tradepilot.analysis.ai.api-key` | empty (AI off: decisions stored as `AI_UNAVAILABLE`) | `ANTHROPIC_API_KEY` |
| `tradepilot.analysis.ai.model` / `effort` / `max-tokens` / `timeout` | claude-opus-5-5 / medium / 8000 / 90 s | `TRADEPILOT_AI_MODEL` |
| `tradepilot.analysis.ai.max-dollars-per-day` / `input-dollars-per-million` / `output-dollars-per-million` / `estimated-dollars-per-call` / `max-calls-per-day` | 10 / 4 / 20 / 0.05 / 300 (prices of the model; change them with it; ADR-0128) | `TRADEPILOT_AI_DOLLARS_PER_DAY` |
| `tradepilot.analysis.indicators.*`, `tradepilot.analysis.regime.*` | see `application.yml` | - |
| `tradepilot.tracker.entry-window-bars` / `max-hold-bars` | 1 / 24 | - |
| `tradepilot.signal.min-conviction` / `min-reward-to-risk` / `reference-equity` / `risk-pct` / `max-leverage` | 3 / 1.5 / 10000 / 0.5 (max 1) / 5 (max 5) | - |
| `tradepilot.signal.styles.default-style` / `defaults` / `profiles.*` (ADR-0029) | SCALP / - / Scalp 5m, BTC 200 and gold 10 points, min 1.2R; Intraday 15m, 1.5R; Swing 1h, 1.5R (until chosen in Settings › Signals) | - |
| `tradepilot.signal.market-hours.weekly.*` | XAUTUSD closed Fri 17:00 to Sun 18:00 America/New_York | - |
| `tradepilot.analysis.indicators.pivot-bars` | 3 (candles each side of a swing point) | - |
| `tradepilot.signal.target-check.points` / `days` / `max-hold-bars` | BTCUSD 200, XAUTUSD 8 / 90 / 24 | - |
| `tradepilot.marketdata.health.max-lag-p95` / `window` / `max-silence` / `max-clock-ahead` / `slow-ack` / `max-slow-acks-per-hour` / `recover-after` | 2500 ms (ADR-0053) / 10 s / 5 s / 500 ms / 3 s / 3 / 30 s | - |
| `tradepilot.trading.manager.enabled` / `every` / `partial-fraction` / `break-even-buffer-pct` / `trail-atr-multiple` / `min-stop-gap-atr` / `time-stop-bars` / `max-exit-attempts` / `pending-give-up-after` | true / 2 s / 0.5 / 0.1 % / 2.0 / 0.25 / 0 (off, ADR-0116) / 3 / 2 min | `TRADEPILOT_TRADING_MANAGER_ENABLED` |
| `tradepilot.backtest.maker-fee-pct` / `taker-fee-pct` / `fee-tax-pct` / `slippage-ticks` / `default-days` / `max-days` / `keep-runs` | 0.02 % / 0.05 % / 18 % / 1 / 90 / 365 / 50 | - |
| `tradepilot.context.news.feeds` / `keywords` / `refresh-every` / `max-age` / `max-headlines` / `event-horizon` | CoinDesk, Cointelegraph, Google News gold / BTCUSD bitcoin, btc, crypto; XAUTUSD gold, bullion / 10 min / 12 h / 8 / 6 h | - |
| `tradepilot.context.fear-greed.url` / `refresh-every` / `symbols` | alternative.me / 1 h / BTCUSD | - |
| `tradepilot.context.calendar-feed.api-key` / `countries` / `impact` / `refresh-every` / `lock-before` | empty (feed off) / US / high / 12 h / 2 h | `FINANCECALENDAR_API_KEY` |
| `tradepilot.signal.adopted.ai-must-agree-on-testnet` (ADR-0143) | false | `TRADEPILOT_STRATEGIES_NEED_AI` |
| `tradepilot.signal.strategies-lead.enabled` (ADR-0144) | on | `TRADEPILOT_STRATEGIES_LEAD` |
| `tradepilot.range-trial.enabled` (ADR-0146) | on | `TRADEPILOT_RANGE_TRIAL_ENABLED` |
| `tradepilot.hour-trades.enabled` (ADR-0209) | on | `TRADEPILOT_HOUR_TRADES_ENABLED` |
| `tradepilot.news-move.enabled` (ADR-0168) | on | `TRADEPILOT_NEWS_MOVE_ENABLED` |
| `tradepilot.research.trial.days` (ADR-0148) | 3 (0 switches trials off) | `TRADEPILOT_STRATEGY_TRIAL_DAYS` |
| `tradepilot.discipline.results-size.enabled` (ADR-0138) | on | `TRADEPILOT_SIZE_BY_RESULTS` |
| `tradepilot.keep-awake.enabled` (ADR-0133) | on | `TRADEPILOT_KEEP_AWAKE_ENABLED` |
| `tradepilot.research.max-luck-pct` (ADR-0150) | 5 | - |
| `tradepilot.signal.ready-near.within-ranges` / `quiet-for` / `max-per-day` (ADR-0152) | 1.0 / 60 min / 6 | - |
| `tradepilot.ai-test.enabled` (ADR-0137) | on | `TRADEPILOT_AI_TEST` |
| `tradepilot.discipline.reset-zone` / `max-decision-age` / `max-tick-age` / `evaluate-every` | Asia/Kolkata / 60 s / 5 s / 15 s | - |

**Profiles.** `local` turns on DEBUG logs for `ai.tradepilot`. `json-logs` switches console logs to structured ECS JSON for deployed environments.

# Error handling and logging

- **Exchange errors** are translated once, in `DeltaRestClient`, into the `common` exceptions; callers never parse HTTP codes.
- **API errors** are returned as RFC 7807 problem details.
- **Log pattern** includes time with offset, level, thread, `correlationId` and logger; the `correlationId` is set per candle poll today and per signal later.
- **Never logged:** API keys, secrets, signatures, tokens.

# Testing strategy

| Level | Tools | Examples in the code |
|---|---|---|
| Unit | JUnit 5, Mockito | `DeltaSignerTest`, `DeltaMapperTest`, `TimeframeTest`, `OrderRequestTest`, `CandleCloseWatcherTest`, `ReconnectBackoffTest`, `LivePriceServiceTest` |
| Adapter contract | WireMock | `DeltaExchangeGatewayTest` pins Delta's REST contract including 429 and auth errors |
| Integration | Testcontainers (Postgres/Timescale, Redis) | `JdbcCandleRepositoryIT`, `RedisLatestPriceStoreIT` (run in CI, where Docker is available) |
| Web layer | Spring MVC test support | `MarketControllerTest`, `PriceStreamBroadcasterTest` |
| Live smoke | Delta testnet, run on a developer machine | `DeltaTestnetSmokeTest` via `./gradlew :modules:exchange-delta:testnetSmoke`; `DeltaWebSocketSmokeTest` |
| Frontend | Vitest, Testing Library | `priceBook`, `format`, `feedStatus`, `useLivePrices`, `PriceCard` tests |

Smoke tests are tagged `testnet` and excluded from the normal build, because they need real keys and network access to Delta.

# Build and CI/CD

| Workflow | Trigger | Steps |
|---|---|---|
| `ci.yml` (backend) | Push to master and pull requests that touch `backend/**` | Java 21, Gradle `build` (compile with `-Werror`, Spotless check, unit + WireMock + Testcontainers tests), upload test reports on failure |
| `frontend.yml` (frontend, Phase 1) | Changes under `frontend/**` | `npm ci`, then `npm run check` (format, lint, type check, tests, build) |

**Delivery today:** feature branch → pull request → green CI → Naveen reviews and merges into `master`. **Later:** build a Docker image (`backend/Dockerfile`), push to a registry and deploy to the AWS dev environment.

# Security design (current state)

- No secrets in the repository; `.env` is git-ignored, `.env.example` documents every variable.
- Delta keys: testnet, trade permission only, IP whitelisted; signatures computed in `DeltaSigner`, keys never logged.
- Market endpoints are public price data; the SSE stream is capped at 100 clients.
- Actuator exposes only `health`, `info` and `prometheus`; these must be reachable from the internal network only once deployed.
- User authentication (Spring Security, JWT, refresh tokens, TOTP 2FA) and envelope encryption of user exchange keys arrive with the `user` module; see the HLD security section.

# Keeping this document current

1. Change the code and, in the same pull request, the matching `.mmd` diagram and Markdown source in `docs/design/`.
2. Run `docs/design/tools/build-docs.sh` to re-render diagrams and rebuild both Word files.
3. Record any significant decision as a new ADR and add it to the HLD's decision table.
