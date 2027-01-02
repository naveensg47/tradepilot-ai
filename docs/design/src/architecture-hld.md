---
title: "TradePilot AI"
subtitle: "Architecture and High-Level Design (HLD)"
author: "Naveen (owner) · prepared with Claude"
date: "Version 1.3 · 27 December 2026"
---

# Document control

| Field | Value |
|---|---|
| Document | Architecture and High-Level Design (HLD) |
| Version | 1.3 (as built on 27 December 2026, up to ADR-0160 and migration V80) |
| Owner | Naveen |
| Status | Draft for review |
| Companion documents | Technical Design (low-level design): `TradePilot-Technical-Design.docx`; UI sitemap and wireframes: `TradePilot-UI-Sitemap-Wireframes.docx`; Business Requirements (BRD) and original Technical Design Document (TDD) v1.0 in the project workspace; decisions in `docs/adr/` |
| Diagram sources | `docs/design/diagrams/*.mmd` (Mermaid). Regenerate with `docs/design/tools/build-docs.sh` |

**How to read this document.** The HLD answers *what the system is made of and how the parts work together*. It stays above class level. The Technical Design document answers *how each part is built* (classes, configuration, protocols, tests). Every diagram is drawn from a text source in the repository, so diagrams change in the same pull request as the code they describe.

**Where to start.** "The autopilot today" describes what runs now. The sections after it keep the design of each phase as it was built; where the two differ, "The autopilot today" is right.

**Legend used in all diagrams.** Dark blue boxes are built. Dashed grey boxes are planned for a later phase. Orange marks the shared core (`common`).

# Purpose and scope

TradePilot AI is an **autonomous, discipline-first trading platform**. Once per closed candle an AI model reads the market (candles and indicators, funding rate, open interest, and from Phase 3 news, sentiment and the economic calendar) and judges whether there is a setup. Deterministic code computes the entry, stop-loss, targets and size; a **discipline layer the user cannot override in the moment** decides whether the trade is allowed; then the **autopilot** places the trade and manages it to the end (partial exits, break-even, trailing stop, close). Approving each trade by hand remains available as an optional mode.

The product exists to remove what blows most retail accounts: revenge trades, random entries, size increases after a loss and trading blind into news. It promises **discipline and transparency, not daily profit**. Every strategy proves itself on the **Delta Exchange India testnet** with paper money before real money is allowed (go-live gate, section "Phase roadmap and status"). See ADR-0014.

In scope for this document: the system context, the runtime containers, the backend modules, the main runtime flows, data, deployment and the cross-cutting concerns (security, reliability, observability). Out of scope: trading strategy details, per-class design (see the Technical Design document) and the web UI's pages and wireframes (see the UI Sitemap document).

# Goals, constraints and design principles

## Goals

- Show live prices and a clear view of the market (Phase 1, built).
- Produce explainable trade decisions once per candle close per instrument, including why a trade was *skipped* (Phase 2).
- Trade autonomously on the testnet: place bracket orders and manage each trade to its exit, with no human click needed (Phase 2).
- Enforce discipline in code: daily loss limit, trade caps, cooldowns, no size increase after a loss, event blackouts and a kill switch; none can be loosened in the moment (Phase 2).
- Recognise the market regime (trending, ranging, chaotic) and use the playbook that fits, or stay out (Phases 2a and 3).
- Help the human as well as the machine: spot tilt in manual trading, explain each day in a short AI debrief, and compare the user's own trades with the AI's in shadow mode (Phases 3 to 5).
- Read news, sentiment and the event calendar, and prove every strategy version by backtest and paper trading before live money (Phases 3 to 6).
- Keep a full audit trail of every input, decision, veto and order.
- Be a learning project: every part is small, documented and testable.

## Constraints

- One developer; zero spend until the foundation is done (open-source and free tiers only).
- Instruments for v1: Bitcoin (`BTCUSD`) and gold (`XAUTUSD`, the Tether Gold perpetual, because Delta India lists no `XAUUSD`). The list is configuration (`tradepilot.marketdata.live.symbols`); more indexes come later.
- Delta Exchange first; Zerodha later, without rewriting business logic.
- Correctness over speed: no duplicate orders, no unchecked orders. Latency target is under 10 seconds from candle close to order, not milliseconds. This is a swing and intraday system on 15-minute and 1-hour candles, not high-frequency trading.
- Live (real-money) trading is a separate switch, off by default, and opens only after the go-live gate passes.

## Design principles

| Principle | What it means in practice |
|---|---|
| Discipline has the final say | The AI proposes; the discipline layer and risk checks decide. No path to the exchange bypasses them, manual orders included. |
| Tighten now, loosen tomorrow | Stricter limits and the kill switch apply at once; looser limits, and resuming after a lockout, apply only at the next daily reset. There is no "just this once" button. |
| AI for judgment, code for numbers | Claude classifies the setup and explains it; entry, stop-loss, targets and size are calculated by code. The AI never sets size. |
| Stops only move in the trade's favour | Every entry is a bracket order with its stop on the exchange. The trade manager may tighten a stop or exit early; it may never widen a stop or add to a losing trade. |
| Proof before real money | Backtest, then paper autopilot on the testnet, then live at reduced size, then normal size. A changed strategy starts the ladder again. |
| Learning is proposed, never automatic | The daily debrief may suggest changes; a change only happens as a new strategy version that passes backtest and paper trading. |
| Skipping is a decision | A skipped setup is stored with its reason, exactly like a taken one, so the user sees the system being patient. |
| Analyse per instrument, fan out per user | One AI call per candle close per instrument, shared by all users, so AI cost stays flat as users grow. |
| The exchange is the source of truth | Local orders and positions are reconciled to the exchange; the exchange wins. |
| Idempotent by default | Every order has a deterministic client order id, so a retry never trades twice. |
| Everything is auditable | Inputs, AI answers, decisions and orders are stored immutably. |
| Modular monolith first | Strict module boundaries, one deployable; split into services only when load demands it. |

# System context

The context view shows TradePilot AI as one box and everything it talks to. Users reach it through the web app (and, later, Telegram). Only the exchange adapter talks to the exchange.

![System context (C4 level 1)](../diagrams/01-system-context.png){width=100%}

| External system | Why we use it | Interface | From |
|---|---|---|---|
| Delta Exchange India | Market data and order execution | REST `/v2` (HMAC-SHA256 signed for private calls) and WebSocket full ticker + best bid/ask + trades channels (names with fallbacks), merged into one ticker (ADR-0021) | Phase 0 (REST), Phase 1 (WebSocket), Phase 2 (fast channels) |
| Delta Exchange India (derivatives data) | Funding rate and open interest as market context | Part of the `v2/ticker` payload and REST tickers already used | Phase 2 |
| Claude API | Judge the setup (direction, conviction, invalidation) and explain it, including for open trades | HTTPS, JSON output validated against a schema | Phase 2 |
| News, sentiment and calendar feeds | Headlines from public RSS feeds (CoinDesk, Cointelegraph, Google News for gold), the alternative.me crypto Fear and Greed Index, this week's US news from Forex Factory, or financecalendar.com with a key | HTTPS polled on a schedule, kept in memory (ADR-0028) | Built in 3b |
| Economic calendar | High-impact events (CPI, FOMC, jobs data) for trading blackouts | Phase 2: events entered by the owner; Phase 3: automatic feed behind an `EventCalendar` port | Phase 2 manual, Phase 3 feed |
| Telegram Bot API | Trade and lockout alerts, kill switch command, optional approve/reject buttons | HTTPS Bot API | Phase 4 |
| Zerodha Kite | Indian equities and F&O (future) | Another adapter behind the same port | Later |

# Architecture style

## Modular monolith

The backend is **one Spring Boot application** built from Gradle modules, one module per business area (bounded context). Modules call each other through interfaces and in-process Spring events, never through another module's internal classes. Compared with microservices this gives one deployable, one database transaction for "risk check + create order", one log stream for debugging and very low running cost. The price is discipline at module boundaries, which Gradle dependencies enforce at compile time. See ADR-0001.

## Ports and adapters (hexagonal)

Business modules depend on **ports**, which are interfaces in the `common` module: `ExchangeGateway` for request/response calls (candles, tickers, orders) and `MarketDataStream` for pushed data (live prices). The `exchange-delta` module is an **adapter** that implements both ports for Delta. A Zerodha adapter can later implement the same ports with no change to callers, and tests replace the exchange with mocks or WireMock. See ADR-0003 and ADR-0007.

## Event-driven inside the process

Modules publish domain events such as `CandleClosedEvent`, `TickerUpdatedEvent` and `PriceFeedStatusChangedEvent`. Publishers do not know their listeners, so a new module (for example the signal tracker) can react to prices without changing the market-data code. When a module is split out in v2, these events become Kafka topics.

# Containers (runtime building blocks)

![Containers (C4 level 2)](../diagrams/02-containers.png){width=100%}

| Container | Technology | Responsibility |
|---|---|---|
| Web app | React 19, TypeScript, Vite, Tailwind, TanStack Query, React Router, TradingView Lightweight Charts | Sign-in, live prices, candle charts with AI overlays and AI Insights now; next the autopilot status and kill switch, AI decisions, positions, discipline settings, then reports. Talks only to the backend's `/api/v1`. |
| Backend | Java 21, Spring Boot 4.1 (Spring MVC on virtual threads), Gradle | All business logic: market data, market context, analysis, signals, discipline and risk, autopilot execution and trade management, notifications, users. Exposes REST and a server-sent event (SSE) stream. |
| PostgreSQL 16 + TimescaleDB | Relational database with time-series extension; schema managed by Flyway | System of record: candles (hypertable), and later users, signals, decisions, orders, fills and the audit log. |
| Redis 7 | In-memory key-value store with append-only persistence | Short-lived shared state: latest price per symbol (with expiry), later locks and rate-limit counters. |

**Why SSE from the backend to the browser.** Prices flow one way, server to browser. Server-sent events are plain HTTP, pass through proxies, and the browser's `EventSource` reconnects by itself. WebSocket to the browser would add a broker configuration and client library with nothing to send upstream (ADR-0008).

# Backend modules

![Backend modules and their dependencies](../diagrams/03-backend-modules.png){width=100%}

| Module | Responsibility | Status |
|---|---|---|
| `common` | Exchange-neutral domain records (`Candle`, `Ticker`, `Instrument`, `OrderRequest`, `ExchangeOrder`), the ports `ExchangeGateway` and `MarketDataStream`, exchange exceptions | Built |
| `exchange-delta` | Delta adapter: REST client (signing, rate limit, retry, error translation), WebSocket stream (heartbeat, reconnect), mapping Delta JSON to domain records | Built (REST Phase 0, WebSocket Phase 1) |
| `marketdata` | Candle backfill and candle-close detection, `CandleClosedEvent`; live price cache in Redis, `TickerUpdatedEvent`, feed status | Built |
| `api` | REST controllers and the SSE price stream under `/api/v1`; later all user-facing endpoints | Built (market and auth endpoints) |
| `context` | Market context for each decision: funding rate and open interest (Phase 2), news, sentiment and the economic calendar behind swappable ports (Phase 3) | Funding and OI built (2a); news, Fear and Greed and the calendar feed built (3b) |
| `analysis` | Indicators (ta4j), market regime classifier, market snapshot plus context, Claude call, output validation; also re-judges open trades at each candle close; regime playbooks (Phase 3) | Built (2a); trade re-judging by opposite signal in 2c (ADR-0026), playbooks 3 |
| `signal` | Entry, stop-loss and targets by code, reward-to-risk filter, confidence, signal creation; stores skipped setups with the reason | Built (2a) |
| `tracker` | Follows each signal as a paper trade on real-market prices (entry window, targets, stop, time stop), results in R, 1-minute candle replay after any gap (ADR-0019, ADR-0170) | Built (2a) |
| `risk` | Discipline layer (daily loss lockout, trade caps, cooldown, no size-up after a loss, event blackout, delayed loosening), pre-trade checks, position sizing, kill switch; tilt detector for manual trades (Phase 4) | Position sizing built (2a); rest 2b |
| `execution` | Autopilot: fan-out by trading mode, bracket orders, idempotent client order ids; trade manager (partial exit, break-even, ATR trailing stop, time stop, early exit); optional approvals | Bracket orders, trading modes and audit log built in 2c (ADR-0024); trade manager built in 2c (ADR-0026); approvals Phase 4 |
| `reconciliation` | Syncs orders and positions with the exchange at startup and every 20 seconds (fills, expiries, exits with fees); a mismatch pauses the account | Built in 2c (ADR-0024) |
| `backtest` | Replays stored candles through the same signal, discipline and trade-manager code with simulated fills and fees; strategy versions and their results; the simulated broker is reused by shadow mode | Built in 3a (ADR-0027) |
| `notification` | Telegram bot (alerts, kill switch command, optional approvals), in-app notifications; preferences, quiet hours | Alerts (ADR-0050), phone commands (ADR-0051), quiet hours (ADR-0052), weekly what-if and `/debrief` (ADR-0058) built |
| `user` | Accounts, authentication (built in the security baseline), 2FA, encrypted exchange keys, preferences | Auth and two-step sign-in built (ADR-0054); Delta key saved encrypted in Settings (ADR-0057); rest Phase 4 |
| `journal` | Immutable audit log (from Phase 2), daily AI debrief (Phase 3), trade journal, P&L, performance scorecard, go-live gate, shadow-mode comparison (Phase 5) | Audit 2; debrief 3; performance report, go-live check (ADR-0055) and journal notes (ADR-0056) built; shadow 5 |
| `app` | Spring Boot entry point; wires all modules; holds `application.yml` and Flyway migrations | Built |

**Dependency rules.** Every module may depend on `common`. `risk` depends on no trading module, so nothing can bypass it by calling around it: `execution` must call `risk` before every order, and an architecture test enforces that the order-placing port is only used from `execution`. A module may depend on another module's public interfaces and events, never on its implementation classes. Only `exchange-delta` talks to the exchange. Only `app` knows about every module.

# Key runtime flows

## Candle close detection (Phase 0)

The analysis pipeline runs once per closed candle. A scheduled watcher polls every 15 seconds, backfills any gap from Delta's REST API, stores only closed candles and publishes `CandleClosedEvent` for the freshly closed one. ShedLock guarantees that only one instance polls when several run. The same code heals itself after downtime (ADR-0004).

![Candle close detection](../diagrams/06-candle-close-sequence.png){width=100%}

## Live prices to the browser (Phase 1)

At startup the backend seeds prices over REST, then opens one WebSocket to Delta and subscribes to the ticker channel. Each tick is stored in Redis (latest value only, 10-minute expiry) and republished as an in-process event; the SSE broadcaster pushes it to every open browser. A watchdog replaces any connection that is silent for 35 seconds, with exponential backoff and jitter. Prices older than 30 seconds are flagged `stale` to every reader (ADR-0007, ADR-0008).

![Live price flow](../diagrams/05-live-price-sequence.png){width=100%}

## The autopilot today (December 2026)

This section is the short, current picture. It replaces older details below, which are kept to show how the design grew.

![Where trades come from and what every trade passes](../diagrams/17-trade-sources.png){width=100%}

**Where trades come from.** Every source sends the same kind of signal, so every trade passes the same safety checks. The first trade to reach the account holds the market until it closes, because Delta adds all orders of one market into one position.

| Source | When it acts | Is the AI asked? | How the trade ends |
|---|---|---|---|
| Adopted strategies: one scalp, one intraday and one swing place per market (ADR-0136) | At each close of the strategy's own candle size | Not on the testnet (ADR-0143). With real money the AI must agree | As tested: fixed stop and target, the strategy's own time limit |
| New strategies on trial (ADR-0148) | Same, for the first 3 days in a place | No | No order is sent; its trades are worked out from real prices. It keeps practising while those lost 2R or more |
| Multi-day trend trades (ADR-0130, ADR-0145, ADR-0207, ADR-0208) | An hourly close beyond the 5-day high or low, on the side of the 50-day average; Bitcoin also at weekends and on holidays. A start missed while the app was off is joined up to 24 hours later if its move still runs | No, testnet only | Stop 1 average day range away, target twice as far, nothing else |
| Sideways trial (ADR-0146) | A 15-minute close at the edge of a 4-day range in a quiet market | No, testnet only, always one contract | Stop, target, 24 hours, or when another trade is ready on its market (ADR-0173). Switches itself off after losing 3R |
| Trade the news (ADR-0168) | 5 seconds after a Fed, CPI or jobs release, when gold moved 0.1% or more | No, testnet only, at most 1% risk, off until switched on | Stop and target 0.8% away, or 2 hours. Switches itself off after losing 3R |
| Gold night return (ADR-0209) | Monday to Thursday at 17:55 New York, when gold moved more than 0.05% in the world market's pause. Two Bitcoin rules at the US open practise beside it, without orders | No, testnet only, at most 1% risk | Stop 0.3%, target 0.6%, or 35 minutes. Switches itself off after losing 3R |
| The AI's own plans and waiting trades (ADR-0037, ADR-0039, ADR-0061, ADR-0114) | On a schedule, at market opens and at big news; four times less often on a market with a strategy in use (ADR-0144) | It writes the plan; code checks it. A quick second look comes right before a waiting trade is entered (ADR-0134) | Parts are taken at targets 1 and 2, then the stop follows the price |
| One second try after a stop hunt (ADR-0060) | When the price comes back after a wick took the stop | No | Like the trade before it |

**What every trade passes.** One entry at a time per account; one live trade per account and market, enforced by the database (ADR-0075); the discipline layer; weekend and holiday pauses (ADR-0048, ADR-0119); then the size. The size starts at the risk per trade and can only shrink: weaker setups, a market that lost lately (ADR-0138), Sleep mode, Recovery mode and thin holidays (ADR-0110, ADR-0127), Bitcoin and gold moving together (ADR-0062). After a loss the next trade may not risk more than the lost one; a trend trade is held to the last trend trade only (ADR-0149). The approval is checked once more right before the order is sent (ADR-0077).

**How a trade is protected.** The entry goes to Delta with its stop-loss and take-profit attached. On the testnet, prices can drift away from the real market, so the app watches the real price and closes the trade at the planned stop or target itself; the orders on Delta sit slightly further out and act as a backstop if the app stops (ADR-0113). Stops only ever tighten. Every 20 seconds the app compares its trades with Delta and pauses new trades on any difference.

**No closing because of time (ADR-0116).** The exceptions are an adopted strategy's own tested time limit, the 24 hours of the sideways trial, and losing or flat gold trades in the last hour before the weekend (ADR-0120).

**Phone.** Telegram tells the trader about trades, stops and problems, and gives a heads-up when the price comes near a waiting trade (ADR-0050, ADR-0152). It also says when a new strategy's trial ends or goes on (ADR-0157).

**Finding strategies.** A found strategy "passed every check" only when its result is better than the best of all tried combinations would reach by luck (ADR-0150).

**The AI's opinion on rule trades.** Trades taken on a fixed rule without the AI get its opinion a moment after the entry: what speaks for the trade, what against it, and what to watch. It is only for reading; the rule decides (ADR-0175).

**Learning.** After every closed trade the AI writes a short review whose lessons go into later reads (ADR-0135). "Test the AI" measures its forecasts on past markets against chance (ADR-0137, ADR-0140 to ADR-0142). Neither blocks a trade.

**Testnet and real money.** One stored choice decides which Delta account is used (ADR-0109). Results are never added up over both: reports, trades and strategy records show one account at a time (ADR-0153). The multi-day trades, the sideways trial and trading without the AI's yes only run on the testnet.

## Autopilot decision pipeline (Phase 2)

One analysis runs per instrument per candle close and is shared by every account. It first labels the market regime; a chaotic market is skipped without an AI call, so AI cost stays flat as users grow. A valid setup becomes a signal with code-computed levels. Each account then handles the signal according to its trading mode; in `AUTOPILOT` the discipline layer and the pre-trade risk checks run with the live price, and only then is a bracket order placed. Every branch, including "no setup", "R:R too low" and every veto, is written to the database with its reason, so any outcome can be explained on the AI Insights and Autopilot pages.

![Autopilot decision pipeline](../diagrams/07-signal-pipeline.png){width=100%}

**Built in Phase 2a (ADR-0016).** `DecisionPipeline` listens to `CandleClosedEvent` on a virtual thread, so the candle watcher never waits for Claude. It loads the last 300 or more closed candles, computes the ta4j indicator snapshot, classifies the regime, reads funding and open interest (an outage only drops them from the prompt), asks the `SetupJudge` port (Claude, with a validated JSON schema and a daily call budget), then computes stop, targets, reward-to-risk and size in code. The run and any signal are stored in one transaction in `analysis_run` and `signal`; a unique key on symbol, timeframe and candle open time makes a replayed candle a no-op. `SignalCreatedEvent` is published after the commit.

**Orders reach Delta immediately (requirement, built in 2c).** Every trade the application decides to take is sent to Delta at once as a bracket order: the entry together with its stop-loss (and take-profit) on the exchange, never a local queue or a stop held only in memory. The 2c `execution` module handles `SignalCreatedEvent` straight away, runs the discipline and pre-trade checks with the live price, and places the bracket in the same flow. If the exchange rejects the order, nothing is retried silently: the rejection is logged, shown on the Autopilot page, and the signal is marked as not taken.

## Discipline layer (Phase 2)

The discipline layer is a small state machine per account, evaluated before every order and after every closed trade. It exists for the moments a human would break their own rules: after a loss, after a string of losses, before big news and late in a bad day.

![Discipline states of one account](../diagrams/15-discipline-states.png){width=100%}

| Rule | Default (testnet) | When it trips |
|---|---|---|
| Daily loss limit | 3% of equity at the daily reset | No new trades; locked until the next reset |
| Maximum trades per day | 4 | No new trades until the next reset |
| Maximum open positions | 2 (one per instrument) | New entries wait |
| Cooldown after consecutive losses | 2 losses, then 60 minutes | No new trades until the cooldown ends |
| No size increase after a loss | Next trade risk ≤ previous trade risk until a winning day | Size is capped, never raised |
| Risk per trade | 3% of equity; the trader may set up to 50% (ADR-0038) | Size is computed from the stop distance |
| Leverage cap | 5x | Size is reduced to fit |
| Event blackout | 30 minutes before to 30 minutes after a high-impact event | No new entries in the window |
| Minimum checklist score | 60 of 100 (ADR-0020) | The signal is skipped with its score line |
| Latency watchdog | Feed lag p95 over 10 s above 1,000 ms; no tick for 5 s on an instrument with an open trade or pending decision; 3 order acknowledgements over 3 s in an hour | `PAUSED` (reason `LATENCY`); resumes by itself after 30 s healthy |
| Decision freshness | Entry checked more than 60 s after the candle close | That entry is skipped |
| Data health | Price older than 30 s, feed down, AI unavailable, host clock wrong by more than 500 ms | No new entries until healthy |
| Kill switch | User or admin, one click plus a confirmation (web from 2b; Telegram `/panic` and phone page from Phase 4) | Cancels open orders, closes positions with reduce-only orders, locks until the next reset; returns a summary; safe to press twice |
| Sleep mode (Phase 4) | Scheduled (default 23:30-07:00 IST) or "away until" | Overlay: risk halved, 1 open position, minimum score +15; ends only at its planned end |

**Changing the limits.** A change that tightens a limit applies immediately. A change that loosens one is stored as a pending change and applies at the next daily reset; the Settings page shows it with its time. Resuming after a lockout or a kill switch works the same way. Every trip, veto and change is written to `discipline_event`.

**As built in 2b (ADR-0023).** The state is *computed* on every read from a `TradeLedger` port (today's closed trades), never kept as counters, so restarts cannot reset it; only sticky facts (a lockout, a kill, a pending change) are stored. One `PreTradeGate` collects every veto (state, already in this instrument, open positions, score, decision age, price age) and caps risk at the last losing trade's risk. Until orders exist (2c) the `execution` module runs the gate on every new signal for every account, stores the verdict in `pre_trade_check`, and a paper ledger turns allowed checks plus their tracked results into the trades the engine counts. The kill switch closes positions, cancels orders, then closes once more, so no position is left without its stop. A 15-second scheduled pass applies the 00:00 IST reset and logs state changes once.

**As built in 2c (ADR-0024).** Each account chooses where allowed trades go: paper (default) or the exchange. In exchange mode `PreTradeCheckRunner` hands the allowed check straight to `BracketOrderPlacer`, which saves the `trade` row first (client order id `tp-<check id>`, unique), runs last checks (key, testnet unless live trading is on, live price not past the stop or target), sizes from the wallet balance and the allowed risk, and sends a limit entry with stop-loss and take-profit attached. A refusal is stored and shown; a lost answer is looked up later, never resent. `TradeReconciler` (every 20 s) follows each trade to filled, expired or closed (exit price, fees and reason from Delta's order history) and reports a mismatch (unknown position, wrong size, no stop on the exchange, Delta unreachable) through the `ExchangeSyncStatus` port, which the discipline engine shows as PAUSED. The discipline ledger adds paper and real trades, so switching modes never resets a counter.

**Trade manager, as built in 2c part 2 (ADR-0026).** Once an entry fills, `TradeManager` runs the trade to its exit in a 2-second loop on the mark price, under one lock shared with reconciliation: at target 1 (1R) it takes half off with a reduce-only market order and moves the exchange stop to entry plus fees; after that it trails the stop 2 ATR behind the best price at each candle close; it closes at market after 24 candles without target 1 (time stop), when the AI's next signal points the other way (early exit, no extra AI call), or when the user presses Close. Stops only tighten and are edited in place on Delta, so the trade is never without a stop. Its state lives in `trade_management`; reconciliation records every close with all exit fills and the manager's reason.

**Signal candle size, target check and AI budget (ADR-0025).** Candles of 15 minutes, 1 hour and 4 hours are all stored; each instrument's signals use the size chosen in Settings › Signals (BTC 15m, gold 1h by default, table `signal_timeframe`), and the pipeline ignores closes of the other sizes. The target check replays 90 days of stored candles, without AI calls, to show how often the trader's own point target (BTC 200, gold 8) came before the code's stop on each candle size and on the AI's real signals. Claude's cost is capped in dollars per UTC day (default $5) from the tokens on each answer; the cap reads today's spend from `analysis_run` after a restart, and a refused call is recorded as `AI_BUDGET_EXHAUSTED`. The fixed system prompt is cached for an hour on the usual model, so each read pays 5% of the input price for it; cache reads and writes are counted in the budget as input-token equivalents (ADR-0059).

**Trading styles, code candidates and structure stops (ADR-0029).** Each instrument has a trading style chosen in Settings › Signals (table `trading_style`, replacing `signal_timeframe`): Scalp (5-minute candles, first target in the trader's points, BTC 200 and gold 10), Intraday (15 minutes, R targets) or Swing (1 hour). At each close code first looks for a candidate (trend pullback, breakout, range reversal) and checks its stop (beyond the last confirmed swing point) and reward with the style's rules; only then is the AI asked to confirm or reject that plan (prompt `setup-judge-v4`, with news and sentiment). No candidate means `NO_CODE_SETUP` and no AI call. Gold is skipped while real gold markets are closed at the weekend (`MARKET_CLOSED`). "Analyse now" runs the same steps on demand and draws the plan on the chart; it never trades. Risk limits and the discipline layer do not depend on the style.

**Strategy lab (ADR-0030).** The backtest module also finds strategies. It downloads one to two years of real-market candles (5m, 15m, 1h, 4h) from Delta's public history API, without a key, into `research_candle`, kept apart from the testnet candles the autopilot trades on. A code-only search (no AI) replays about a thousand rule sets per run (four setup families, stop and target in each instrument's points per style, break-even on or off) with a fast pessimistic simulator that charges fees and applies the account's discipline limits. It chooses on the older 70% of the history only and judges the chosen ones on the newest 30% they never saw (verdicts: held up, promising, did not hold up). The trader adopts at most one strategy per instrument and style (`adopted_strategy`); the live pipeline reads adoptions through the `AdoptedStrategies` port in `common`. Searches run one at a time in the background and are kept (`strategy_search`).

**Trading an adopted strategy (ADR-0031).** When a strategy is adopted for an instrument's current style, the decision pipeline runs on that strategy's candle size and fires on its family's entry rule (the same `analysis.setup.SetupRules` code the search tested); no signal means no AI call. Stop and target are the strategy's points, with all three targets at the target so the take-profit on Delta closes the whole trade. The AI still confirms with news and sentiment and must agree on the direction; the swing-level and counter-trend checks are not applied because the test had none. The signal records the adoption and its exit rules, and the trade manager runs such a trade on a fixed plan: no partial exit, trailing stop or early exit, the stop moves to the exact entry once at the strategy's break-even point (if any), and the trade is closed at the strategy's time limit.

**Backtest, as built in 3a (ADR-0027).** `BacktestEngine` replays stored candles through the live code: at each signal candle close an idea (every trending close under code rules, or the AI's recorded signal; never a new AI call) passes `DisciplineRules` (daily loss, trades per day, break after losses, news blackout), `SetupEvaluator` (counter-trend, reward-to-risk) and `PositionSizer` on the simulated balance, enters as a one-candle limit order, and is managed with the trade manager's `StopRules` on the finest stored candles. The simulated broker is pessimistic (stop before target inside one candle, moved stops count from the next candle, gaps fill at the open), charges maker and taker fees plus GST and a tick of slippage. Each distinct rule set is stored once as a `strategy_version` (fingerprint of every rule value), and every run in `backtest_run` points at the version it used, so the go-live gate can compare testnet results with the backtest of the same version.

**News in the decision, as built in 3b (ADR-0028).** Feeds are read on a schedule into memory (news every 10 minutes, Fear and Greed hourly, calendar every 12 hours), so a decision never waits for one. At each candle close the pipeline adds up to 8 recent headlines that mention the instrument, the Fear and Greed Index (BTC) and high-impact events in the next 6 hours to the AI's prompt (`setup-judge-v3`). The AI treats news as context, never as a signal on its own; headline text is cleaned and fenced as untrusted input. What the AI saw is stored in `analysis_run.news`. Feed calendar events are stored in `economic_event` like manual ones, so the blackout and the checklist use them with no change; a sync never moves an event less than 2 hours away.

## Pre-trade checklist score (Phase 2b)

Every decision with a plan gets a checklist that any trader can read at a glance. Code computes it from values already stored with the decision; the AI's conviction is only one item. The score is the weight of passed items divided by the weight of applicable items, times 100, so items that do not exist yet (news before Phase 3) are shown as n/a and do not move the score.

| Item | Passes when | Weight |
|---|---|---|
| Trend | Direction agrees with the regime (or the regime is ranging) | 20 |
| Reward-to-risk | R:R ≥ 2.0 (1.5 to 2.0 counts half) | 15 |
| AI conviction | 4 or 5 out of 5 | 15 |
| Volume | Signal candle volume ≥ its 20-candle average | 10 |
| Momentum room | Long: RSI(14) < 70; short: RSI(14) > 30 | 10 |
| Funding | Our side is not crowded (\|funding\| < 0.03% per 8 h, or funding pays our side) | 10 |
| Open interest | OI on the real market rose over 6 hours with price moving our way over the last 4 candles; n/a when the change is zero or unknown (ADR-0169) | 10 |
| Event clear | No high-impact event within 2 hours | 10 |
| News | Sentiment not against the trade (stays n/a: from 3b the AI weighs the news inside its verdict, ADR-0028) | 10 |

Shown everywhere as one line, for example `Score 78 · trend ✓ R:R ✓ AI ✓ volume ✓ RSI ✓ funding ✓ OI ✗ event ✓ news n/a`. Items, weights and the minimum score belong to the strategy version.

## Managing an open trade (Phase 2)

After the entry fills, the trade manager owns the trade until it closes. It reacts to live prices between candles and asks the AI at each candle close whether the setup is still valid. It can only reduce risk.

![Lifecycle of a managed trade](../diagrams/16-managed-trade-states.png){width=100%}

| Step | What happens |
|---|---|
| Entry | Bracket order: entry plus a stop-loss on the exchange; idempotent client order id |
| Target 1 | Close half; move the stop to break-even (plus fees) |
| Trailing | Stop trails at a multiple of ATR behind the best price, moved only in the trade's favour |
| Time stop | Close if the trade has not reached target 1 within a set number of candles |
| Early exit | Close if the AI reports the setup invalidated, or the kill switch fires |
| Exit | Stop, target 3, time stop, early exit or kill switch; result goes to the journal and the discipline counters |

## Market regime switch (Phase 2a, playbooks Phase 3)

Most strategies work in one kind of market and lose in another: trend-following bleeds in a range, and mean reversion is run over in a trend. The regime classifier labels each candle close with code, so the label is repeatable and can be backtested; Claude receives it as context and may add nuance, but cannot override it.

| Regime | Detected by (defaults) | Phase 2 behaviour | Phase 3 playbook |
|---|---|---|---|
| Trending up / down | ADX(14) ≥ 25 and EMA 50 sloping in that direction | Normal analysis | The playbook's trending strategy (optionally "with the trend only"), or stand aside |
| Ranging | ADX(14) < 20 and narrow Bollinger bands | Normal analysis | The playbook's sideways strategy, or stand aside |
| Chaotic | ATR above its 95th percentile of 90 days, or a price gap | **Stay out** (skip, reason stored) | Stay out |

Between the thresholds the previous label holds (hysteresis), so the regime does not flicker.

**Built in Phase 3 (ADR-0032).** Playbooks are found, not hand-written. The strategy search labels every research candle with the same classifier (percentile window capped at the live lookback), drops signals in chaotic markets as live does, and replays its grid per market kind. The best few trending and sideways strategies of one candle size are combined (either may be "stand aside"), replayed together as one account, chosen on the training months and judged on the unseen months. Adopting a playbook stores its parts as `adopted_strategy` rows with `regime` and `playbook_id` (Flyway V19). Live, the regime at each candle close picks the part; a market kind without one skips with `PLAYBOOK_STANDS_ASIDE`, no AI call.

## Human-side features (Phases 3 to 5)

The autopilot is disciplined by construction; the person using it is not. These features watch and teach the human (ADR-0015).

| Feature | What it does | Built from | Phase |
|---|---|---|---|
| Daily AI debrief | Each evening (default 21:00 IST) one Claude call turns the day's stored decisions, trades, skips, vetoes, regimes and discipline events into a short note: what happened, why, observations. Numbers come from code. Observations are proposals, never automatic changes. | `journal` scheduled job, `daily_debrief` table | 3 (in app), 4 (Telegram) |
| Tilt detector | Scores manual trading for revenge patterns: entry within 15 minutes of a loss, size up after a loss, rising trade rate, widened or removed stop, unusual hours. Over the threshold, manual trading pauses 30 minutes with a calm message naming the behaviour; ending it early waits for the reset. | `risk.discipline`, `discipline_event` type `TILT` | 4 (with manual trading) |
| Weekly "what if" report | Every Sunday 20:00 IST the week's recorded decisions that had a plan are replayed through the simulated broker and trade manager, with fees and no AI calls: actual, every signal, high score only (≥ 75), none, and a sweep of minimum scores. Findings are proposals. | `backtest` simulated broker, `what_if_report` table | 3 (in app), 4 (Telegram) |
| Sleep mode | While the user is away, a tighter overlay applies (risk halved, one open position, minimum score +15) and Telegram reports only unusual events: a move over 3 ATR in one candle, lockout or kill, a stuck or rejected order, a reconciliation mismatch, a latency pause over 5 minutes, a position without a stop. The end time is fixed at the start. | `risk.discipline`, `notification`, `sleep_session` table | 4 |
| Panic button | The kill switch made phone-first: Telegram `/panic` with a 60-second confirm button, and a phone `/panic` page installable as a PWA, both on the same idempotent endpoint as the web kill switch | `notification`, `api`, web app | 4 (web kill switch 2b) |
| Shadow mode | The AI trades a simulated twin of the account (simulated broker from the backtester, live prices, never the exchange) next to the user's own trades; reports compare the two over time. Also a safe first step on a live account. | `backtest` simulated broker, `journal`, `shadow_trade` table | 5 |

# Data architecture

## Stores and what lives where

| Store | Data | Lifetime | Why here |
|---|---|---|---|
| PostgreSQL (TimescaleDB hypertable) | `candle`: OHLCV per symbol, timeframe, open time | Permanent | Time-series queries with plain SQL; automatic time partitioning (30-day chunks) |
| PostgreSQL | `shedlock`: lock rows for scheduled jobs | Short | Single runner across instances, no extra infrastructure |
| PostgreSQL | `app_user`, `refresh_token` (security baseline) | Permanent | Accounts and sessions |
| PostgreSQL | `analysis_run` (one row per symbol, timeframe and closed candle: regime, indicators, AI verdict, outcome and skip reason) and `signal` (code-computed entry, stop, targets, size) (Phase 2a) | Permanent, append-only | Explains every decision on the AI Insights page; idempotent per candle |
| PostgreSQL | `signal_event`: each step of a signal's paper trade (entry, targets, stop, expiry, time stop) with price, time and source; tracking columns on `signal` (Phase 2a) | Permanent, append-only | Measures signal quality in R before any order exists |
| PostgreSQL (planned) | Credentials (encrypted), discipline profiles and events (including tilt), pending setting changes, economic events, market context, account decisions, managed trades, orders, fills, notifications, positions, strategy versions, backtest runs, daily debriefs, shadow trades, what-if reports, sleep sessions | Permanent, audit tables append-only | Transactions and constraints (for example unique client order id) |
| Redis | `tradepilot:ticker:<SYMBOL>`: latest ticker as JSON | 10-minute expiry | Fast shared read; the expiry means an outage can never serve hours-old prices |

## Data model

![Data model: built tables (with columns) and planned tables](../diagrams/10-data-model.png){width=100%}

**Rules.** Prices and quantities are `NUMERIC` in the database and `BigDecimal` in Java, never floating point. Timestamps are `TIMESTAMPTZ` in UTC. The schema changes only through versioned Flyway migrations in `backend/app/src/main/resources/db/migration`; a migration is never edited after it is merged.

# Deployment

![Deployment: local today, AWS planned](../diagrams/04-deployment.png){width=100%}

| Environment | Purpose | Exchange | Infrastructure | Status |
|---|---|---|---|---|
| local | Development | Delta testnet, WireMock in tests | Docker Compose at repo root (TimescaleDB, Redis, optional app container); backend from IntelliJ, frontend from VS Code with Vite proxy | In use |
| CI | Build and test every pull request | WireMock; Testcontainers for Postgres and Redis | GitHub Actions (separate backend and frontend workflows, run only when their folder changes) | In use |
| dev | Paper autopilot running around the clock | Delta testnet | AWS ap-south-1: one EC2 with Docker Compose, RDS PostgreSQL | Phase 6 (until then, Naveen's machine) |
| prod | Live trading after the go-live gate | Delta production, reduced size first | AWS ap-south-1: static egress IP (whitelisted on Delta), Multi-AZ RDS, ElastiCache, Secrets Manager / KMS | Phase 6 |

# Cross-cutting concerns

## Security

| Area | Design |
|---|---|
| Secrets | Never in the repository. Local: `.env` (git-ignored). Deployed: AWS Secrets Manager, injected as environment variables. Logs never contain keys, tokens or signatures. |
| Exchange keys | Trade-permission keys only (no withdrawal) and IP whitelisting on Delta. A key saved in Settings is AES-256-GCM encrypted with `TRADEPILOT_ENCRYPTION_KEY` from the environment and shown only as its last four characters (ADR-0057); on AWS this becomes envelope encryption with a KMS data key. |
| User access | Spring Security with short-lived JWT access tokens, rotating refresh tokens and login lockout (built, ADR-0009) and optional two-step sign-in with an authenticator app code (TOTP, built, ADR-0054). Market data reads are public; everything that can trade, including the kill switch and discipline settings, needs a signed-in user. |
| Live trading | Off unless `tradepilot.trading.live-enabled=true` **and** the strategy version has passed the go-live gate. The UI and every alert show TESTNET or LIVE. |
| Transport | HTTPS everywhere outside the host; Delta private calls signed with HMAC-SHA256 over method, timestamp, path, query and body. |
| Supply chain | Compiler warnings fail the build today. Planned: Dependabot updates and OWASP dependency check in CI. |

## Reliability

- **Idempotent orders:** client order id = hash(user, signal, leg) with a unique constraint; order placement is never blindly retried, because a timeout does not prove failure.
- **Outbox pattern** (planned): decisions and orders are written in the same transaction as an outbox row and sent after commit.
- **Reconciliation:** every 60 seconds and on startup; mismatches alert and pause that user's trading.
- **Self-healing data:** candle gaps are backfilled on the next poll; the WebSocket reconnects with backoff, and a generation counter ignores callbacks from replaced connections.
- **Fail safe:** on stale data, exchange errors or AI outage the system stops opening new trades; bracket orders already on the exchange keep protecting open positions.
- **Restart safety:** on startup the autopilot reconciles first and trades second; discipline counters are rebuilt from the database, so a restart never resets a lockout.

## Observability

- **Logs:** levelled (DEBUG detail, INFO milestones, WARN recoverable, ERROR needs attention), with a `correlationId` per flow; JSON (ECS) format in deployed environments via the `json-logs` profile.
- **Metrics and health:** Spring Actuator (`/actuator/health`, `/actuator/prometheus`) with Micrometer; dashboards and alerts in Prometheus/Grafana later.
- **Business health:** AI cost per day, decisions taken and skipped by reason, time spent in each regime, tilt triggers, discipline vetoes and lockouts, open managed trades, WebSocket reconnects, reconciliation mismatches.

## Performance and scale

v1 handles a handful of instruments at 15-minute or 1-hour candles: about one analysis per instrument per hour and a few price ticks per second. One small instance is enough. Virtual threads let simple blocking code handle many concurrent I/O calls (ADR-0002).

# Evolution path

1. **More brokers:** add a `exchange-zerodha` adapter implementing `ExchangeGateway` and `MarketDataStream`.
2. **Several app instances:** move SSE fan-out to Redis Pub/Sub behind the existing events; ShedLock already guarantees single runners.
3. **Split services (v2), only if load demands:** `marketdata`, `analysis` and `execution` become services; in-process events become Kafka topics (`candle-closed`, `signal-created`, `order-requested`) without rewriting business logic.

# Phase roadmap and status

The roadmap was re-sequenced on 7 December 2026 for autonomous trading (ADR-0014). Every feature in the earlier plan is still here; the autopilot and discipline layer move forward, and approving each trade becomes an optional mode. Each phase ships backend and frontend side by side as separate pull requests, with ADRs and a learning note.

| Phase | Scope | Status |
|---|---|---|
| 0: Foundation | Module structure, Delta REST adapter, candle backfill and close events, CI | Done (PR 1) |
| 1: Live prices | Delta WebSocket, Redis cache, REST + SSE API; first web UI with live price cards and chart; security baseline (JWT sign-in) | Done (PRs 2-6, 8-10) |
| 2: Signals and paper autopilot (testnet) | **2a Signals:** ta4j indicators, market regime classifier (stay out when chaotic), funding rate and open interest, Claude decision with schema validation, code-computed levels, signals and skipped setups, tracker. UI: app shell and routes, sign-in, Instrument detail, AI Insights. **2b Discipline:** discipline layer and pre-trade checks, position sizing, **checklist score** and minimum-score rule, **latency watchdog** and decision freshness, manual event calendar, kill switch with summary, delayed loosening. UI: Settings › Discipline. **2c Autopilot:** trading modes, bracket orders on the testnet, trade manager, reconciliation, audit log. UI: Autopilot page, Positions & Orders. | Done: 2a (ADR-0016 to ADR-0019), 2b (ADR-0023), 2c (ADR-0024, ADR-0026); candle size per instrument (ADR-0025) |
| 3: News, sentiment, backtesting and debrief | News and sentiment feeds and an automatic economic calendar behind ports, added to the AI's context; backtest engine with simulated fills and fees; strategy versions; **regime playbooks** (trend-following, mean reversion, stay out) proven per regime; **daily AI debrief**; **weekly "what if" report**. UI: Strategies & Backtest (with a What if tab), news on Instrument detail, Daily debrief page. | 3a backtest and strategy versions built (ADR-0027); 3b news, Fear and Greed and automatic calendar built (ADR-0028); 3c strategy lab (2-year history, search checked on unseen months, adopt per style) built (ADR-0030), and adopted strategies trade as tested (ADR-0031); regime playbooks built (ADR-0032); nightly review built (ADR-0043); what-if report built (ADR-0058, from the tracked calls instead of a broker replay) |
| 4: Users, alerts and approval mode | Sign-up, encrypted per-user exchange keys, per-user fan-out, Telegram alerts and kill switch command, optional approve-each-trade mode (web and Telegram), manual Trade page behind the same discipline checks, **tilt detector** for manual trades, **sleep mode**, **panic button** (Telegram `/panic` and phone page), debrief and what-if on Telegram, Dashboard, 2FA. | Telegram alerts built (ADR-0050); phone panic button (Telegram `/status`, `/panic` and phone Panic page) built (ADR-0051); sleep mode built (ADR-0052); two-step sign-in built (ADR-0054); Delta key in Settings, stored encrypted, built (ADR-0057; one exchange account for now); manual Trade page, tilt detector and shadow mode skipped (Naveen trades only through the autopilot); morning report, weekly what-if, `/debrief` and `/whatif` on Telegram built (ADR-0058); the rest planned |
| 5: Journal, reports and go-live gate | Trade journal with notes, P&L, performance scorecard (expectancy, win rate, profit factor, maximum drawdown, discipline record), go-live readiness check; **shadow mode** (AI's simulated twin compared with the user's own trades). UI: Portfolio / Reports with a You vs AI tab. | Performance report and go-live readiness check built (ADR-0055); trade journal notes built (ADR-0056); the rest planned |
| 6: Deploy and go live | AWS ap-south-1 (EC2, RDS, Secrets Manager/KMS, static IP), monitoring and alerting, paper autopilot around the clock, then live trading at reduced size once the gate passes. | Planned |
| Later | Zerodha adapter, more instruments and indexes, visual strategy builder, splitting services if load demands. | Later |
| End of development (agreed 2026-12-14) | Stop-hunt-proof stops (buffer beyond swings and round numbers by wick size, one re-entry after a wick stop-out); BTC and gold treated as one bet when the same driver (for example the dollar) moves both, with a shared risk cap; "Ask the AI" box on the chart (free-text question answered from the live read, zones drawn). | Stop-hunt-proof stops and one re-entry built (ADR-0060); shared BTC and gold risk cap built (ADR-0062); "Ask the AI" built (ADR-0125) |
| Opportunity pipeline (agreed 2026-12-14, ADR-0063) | A measure: execution quality, opportunity funnel, replay of stored trade maps on real-market 1m candles. B execution reliability. C 1m event detection and one opportunity ledger. D shadow sources promoted by evidence. E missed-entry re-arm on retest. F calibration. Each later phase needs its own ADR and agreement. | A in progress (reports only, no trading change); B-F proposed |
| Daily ideas of 2026-12-15 (approved by Naveen) | Size by setup quality (A+ full risk, weaker half); chart picture with Telegram trade alerts (entry, stop, TP1-3, exit, the AI's reason); replay any past day on the chart at 10x with plans, triggers, entries and exits. | Built (ADR-0064, ADR-0065, ADR-0066) |
| Daily ideas of 2026-12-16 (approved by Naveen) | Opening-bell setup (15-minute opening range at the London and New York opens; a breakout or fake-out makes the AI read at once); protect a good day (half size, or stop, once the day is up 2%); trail the stop under each new 5-minute swing point after target 1. | Built (ADR-0074, ADR-0072, ADR-0073) |
| Built from 18 to 27 December | Testnet or real account switch; Recovery mode; chart levels drawn by the trader; the AI picks the trade type; level calls; Ask the AI; holiday guard and weekend preparation; trading moods; second look; trade reviews; three strategy places per market; multi-day trend trades; sideways trial; trial for new strategies. | Built (ADR-0109 to ADR-0153) |
| Daily ideas of 2026-12-17 (approved by Naveen) | After-the-news setup (once the first 5-minute spike after big news settles, the AI reads at once for the follow-through or the reversal); buyers vs sellers meter from the real market's trades (no entry while the other side is in control); morning game plan before the London open (lean, key prices, news times and opens) on Home and Telegram. | Built (ADR-0078, ADR-0079, ADR-0080) |

## Go-live gate

A strategy version may trade real money only when all of these hold on the testnet. The scorecard is computed from the journal (Phase 5) and checked by code, not by eye.

| Check | Threshold (default) |
|---|---|
| Time and sample | At least 4 weeks and 50 closed trades on the testnet with this version |
| Expectancy | Positive average result per trade after fees and funding |
| Maximum drawdown | Within the configured limit (default 10% of starting equity) |
| Backtest agreement | Testnet results within the range the backtest predicted |
| Discipline | Zero rule violations; every lockout honoured |
| Operations | Zero unresolved reconciliation mismatches; no unprotected position at any time |

Going live starts at a quarter of the normal risk per trade for the first two weeks. Any change to prompts, indicators, levels or management rules creates a new strategy version that climbs the ladder again.

# Architecture decisions

| ADR | Decision |
|---|---|
| 0001 | Modular monolith, not microservices |
| 0002 | Spring Boot 4 and blocking RestClient on virtual threads |
| 0003 | Exchange access through a port and adapters (hexagonal) |
| 0004 | Detect candle closes by REST polling |
| 0005 | Gradle (Kotlin DSL) over Maven |
| 0006 | Git workflow: master, feature branches, reviewed pull requests |
| 0007 | Live prices from Delta's WebSocket, cached in Redis |
| 0008 | Server-sent events to push prices to the web UI |
| 0009 | Spring Security with JWT access tokens and rotating refresh tokens |
| 0010 | Flyway owns the schema; every table documents why it exists |
| 0011 | Web UI: one app shell with a left sidebar and URL routes |
| 0012 | Frontend stack and dev proxy |
| 0013 | Stereotype annotations over `@Bean` factory methods |
| 0014 | Autonomous trading (autopilot) behind a non-overridable discipline layer; proof ladder before live |
| 0015 | Market regime switch, tilt detector, daily AI debrief and shadow mode |
| 0016 | Phase 2a decision pipeline: ta4j indicators, code regime classifier, Claude judges via the SDK with structured output, code sets levels and size |
| 0017 | TradingView-style chart on Lightweight Charts with our own candles and AI overlays |
| 0018 | Browser session: access token in memory, refresh token in localStorage, single-flight refresh |
| 0019 | Signal tracker: every signal followed as a paper trade, results in R |
| 0020 | Checklist score, latency watchdog, panic button, sleep mode and weekly "what if" report |
| 0021 | Real-time prices: fast WebSocket channels merged by exchange timestamp |
| 0023 | Phase 2b discipline layer: computed state, one pre-trade gate, paper ledger until 2c, kill switch closes before it cancels |
| 0024 | Phase 2c execution: bracket orders saved before sending, reconciliation as source of truth, paper and real ledgers added up |
| 0025 | Signal candle size per instrument, free target check replay, daily AI budget in dollars |
| 0026 | Phase 2c trade manager: partial exit, break-even, ATR trailing stop, time stop, early exit, close by hand; stops only tighten |
| 0027 | Phase 3a backtest: replay through the live rules with a pessimistic simulated broker and fees; no AI calls; strategy versions by fingerprint |
| 0028 | Phase 3b news, Fear and Greed and an automatic economic calendar from free feeds, read on a schedule; news is AI context only (prompt v3) |
| 0029 | Trading styles (Scalp, Intraday, Swing), code setup candidates before the AI (prompt v4), swing-point stops, gold weekend pause, Analyse now |
| 0030 | Strategy lab: two years of real-market public candles, a code-only search chosen on older months and judged on unseen months, adopt per instrument and style |
| 0031 | The autopilot trades an adopted strategy as tested: shared entry rules, fixed stop and target, AI still confirms, break-even and time limit |
| 0032 | Regime playbooks: strategies searched per kind of market, combined and judged as one account; the live regime picks the part or stands aside |
| 0022 | Real-time prices: merge Delta `l1_orderbook` and `all_trades` onto `v2/ticker`; trading reacts to the in-process event, the UI stream conflates |
| 0033 | Entry filters for scalps: only with the 1h and 4h trend ("Big picture"), only in London and New York hours, decided by code before the AI; the open trade drawn live on the chart |
| 0034 | Analyse real-market candles (chart a trader sees), keep orders on the testnet moved to its live price with the same point distances |
| 0035 | Price action reader: structure, key levels, candle shapes |
| 0036 | Prediction scorecard: every call (direction, entry, stop, TP1-3) against what happened, win rate and points per instrument, from the signal tracker |
| 0037 | The AI reads the market itself every 15 minutes when code finds no setup and plans its own stop and TP1-TP3 |
| 0038 | Default risk per trade 3%; every limit the trader sets may go up to 50 (risk, daily loss, leverage, trades) |
| 0039 | Top-down 4h/1h/15m/5m read: up to two ready trades per read, entered by code the moment the live price reaches the trigger |
| 0040 | Trading-terminal chart (zoomed-in 15m, O/H/L/C legend, key levels, AI waiting trades with hover notes, remembered timeframe) and a scannable Autopilot page |
| 0041 | Smarter exits: at target 2 bank a second part, lock the stop at target 1 or better, then trail 1 ATR toward target 3 |
| 0042 | Home dashboard (today, open trades at live prices, balance, AI win rate, limits, waiting trades, calls), menu ordered by use with icons, one signed-dollar format |
| 0043 | Nightly review at 06:30: the AI writes yesterday's lessons (fed into every read) and a morning report |
| 0044 | Every plan's TP1 is at least twice the round-trip costs (gold 6 points) |
| 0045 | Stronger model (claude-fable-5-2, high effort) only at key moments |
| 0046 | Thumbs up or down plus a note on any AI read: fed into the next reads on that instrument and into the nightly review |
| 0047 | Live market inputs at every read: order book liquidity and walls, dollar index, US 10-year yield, crude, high-impact news alerts with forecasts (free sources, fail soft) |
| 0048 | Weekend pause for every instrument (Friday 17:00 to Sunday 18:00 New York), on by default, switch in Settings |
| 0049 | Modern Autopilot page (status hero, ring gauges, one card look) and "how this call played out" chart instead of a static one |
| 0050 | Telegram alerts (free Bot API) for trades, targets, closes, ready trades, morning report, safety stops and outages |
| 0051 | Panic from the phone: Telegram /status and /panic (60-second one-time confirm button, only the trader's private chat), and a phone Panic page with a 2-second hold, both using the same kill switch |
| 0052 | Sleep mode: a schedule or "away until" applies safer limits (half risk, one trade, score +15, longer break), cannot be ended early, and only unusual alerts go out, with one wake-up summary |
| 0053 | More trades from the same reads: breakout ready trades no longer dropped, balance read retried, orders sized to free margin, 2.5 s lag limit, unfilled entries not counted, Bitcoin read hourly, budget kept for the market opens |
| 0054 | Two-step sign-in: password then a six-digit authenticator app code (TOTP), secret AES-GCM encrypted with TRADEPILOT_2FA_KEY (now TRADEPILOT_ENCRYPTION_KEY), each code once, 10 one-time recovery codes |
| 0055 | Performance report (win rate, expectancy, profit factor, drawdown, streaks, per instrument, discipline record) and a go-live readiness check computed by code from the testnet trades |
| 0056 | Trade journal: a note and tags on any trade (trade_note, V32), read by the nightly review so the trader's observations become lessons for the AI |
| 0057 | Delta key in Settings: saved AES-GCM encrypted (exchange_api_key, V33) with TRADEPILOT_ENCRYPTION_KEY (was TRADEPILOT_2FA_KEY), checked with Delta on save and rolled back if refused, used without a restart, .env as fallback |
| 0058 | Weekly "what if" report: the AI's finished calls replayed in R under other rules (traded or not, conviction, instrument, side, session, exit at Target 1 or 2), findings only with 8+ calls a side |
| 0059 | Prompt caching: the AI's fixed instructions are cached for an hour on the usual model (reads cost 5% of input), cache tokens counted in the $5 budget as input-token equivalents |
| 0060 | Stop-hunt-proof stops: the AI's stop moves past nearby swings and round numbers by a buffer from the market's wicks (only if the trade still passes every check), and one re-entry after a wick stop-out (ready_trade.re_entry_of_trade, V34) behind the discipline layer |
| 0061 | Trade map: the AI plans up to four ready trades at levels that persist across reads (cancel by number), code enters at the trigger and never chases |
| 0062 | Shared risk cap: open trades on markets whose hourly moves correlate 0.5+ and point the same way are one bet, risking together at most 1.5x the per-trade risk |
| 0063 | Opportunity pipeline, measure first: execution quality report, opportunity funnel and replay of stored trade maps on real-market 1m candles (as lived and to expiry, after fees) |
| 0064 | Size by setup quality: A+ setups (AI conviction 4+, checklist 75+, 1h/4h trend agreeing) risk the full per-trade risk, weaker setups half |
| 0065 | Telegram trade charts: "trade opened" and "trade closed" alerts carry a PNG (candles, entry, stop, TP1-3, exit, risk/reward zones) drawn with Java2D, with TP1-3 and the AI's one-line reason in the text |
| 0066 | Day replay: any past day (IST, up to 30 days back) on the chart at 10x or faster, with the AI's plans, triggers, entries, targets and exits from the stored tables, real-market 1m candles and each plan's to-expiry what-if from the map replay |
| 0067 | Realistic strategy backtests: per-instrument fees, spread, fast-market stop slippage, trade-through targets and real funding |
| 0068 | Designated exchange owner: one configured account may act on the shared Delta key (orders, manual close, wallet, key changes, panic) |
| 0069 | Emergency closure verification: the panic result lists only what a final exchange check confirms, symbol by symbol |
| 0070 | One identity per browser session: a generation counter drops late refreshes and retries, a fresh query cache per account, tabs follow each other's sign-in and sign-out, refreshes take turns across tabs |
| 0071 | Private review inputs only from the exchange owner |
| 0072 | Protect a good day: once today's realised profit reaches goodDayPct of the balance (default 2%, 0 = off), the rest of the day risks half as much, or stops until midnight if goodDayStop = 1 |
| 0073 | Swing trail: after target 1 the stop follows each new 5m swing low (high on a short) minus 0.1 ATR, only ever tightening |
| 0074 | Opening bell: 15-minute opening range at London 08:00 and New York 09:30 |
| 0075 | One entry at a time per account (EntryLock around check, record and order) and one live trade per market (V42 partial unique index) |
| 0076 | Discipline profit per mode (Naveen's choice): daily loss and good day read only the current mode's profit against its own balance |
| 0077 | Final admission fence: right before an exchange order is sized and sent, the approval is checked again (state, signal age, risk now vs approved) and a stale approval is rejected, never resized up |
| 0078 | After the news: once the first 5m candle after a high-impact release (the spike, at least 1.5 usual candles) closes, a strong close beyond it (follow-through) or back past its start (reversal) within 60 minutes makes the AI read at once (NEWS_FOLLOW_THROUGH / NEWS_REVERSAL, prompt v11) |
| 0079 | Buyers vs sellers meter: taker share of the real market's last 3 minutes of trades (Delta public tape, polled every 3 s) |
| 0080 | Morning game plan: at 07:00 London the AI writes each market's lean, key prices and if-up / if-down plan next to today's news times and opens |
| 0081 | Late candle closes: a close seen more than 90 s after the candle ended (restart, outage, slow exchange) is stored as a LATE_CLOSE skip with no AI read, ready trade or re-entry |
| 0082 | Close trace: each candle close and every trade-map idea it armed end in one named stage (not read, passed, read failed, waiting, expired, replaced, not checked, paper, vetoed, send failed, sent, not filled, filled) with reason and seconds from the close |
| 0083 | Policy parity: one matrix of how search, backtest, map replay, paper and exchange treat good day, swing trail, opening bell, exits, costs, fills and data |
| 0084 | Stored alert receipts (V44: delivered parts and tries per retried feed row, no text or secret) so a restart never resends a chart or resets tries |
| 0085 | Strategy adoption record (V45, append-only, trigger refuses update/delete) |
| 0086 | Market radar: 1m and 5m closed candles plus 3m bars built from complete UTC-aligned minutes, read by the price action reader per instrument |
| 0087 | Bounded AI: enter/wait/reject, invalid or late answers cannot trade, the AI holds no risk or size field (pinned by test), budget, prompt versions and latency in one table |
| 0088 | Day replay as of a moment (no later candle, ending or hypothetical result), actual against hypothetical per plan, and private versioned learning proposals (V46, words never edited, decided by the trader, never applied by the app) |
| 0089 | Trigger direction, estimated net R and closed five-minute range context |
| 0090 | Day replay evidence after a recorded chase veto |
| 0091 | Decision attribution and regime-qualified offline challengers |
| 0092 | Frozen strategy comparison in research: Added by ChatGPT; research and evidence only, no trading rule changed |
| 0093 | Can prior evidence select a better playbook? Added by ChatGPT; research and evidence only, no trading rule changed |
| 0094 | Bound price excursions and measure fixed target economics |
| 0095 | Direction quality and trend reclaim: Added by ChatGPT; research and evidence only, no trading rule changed |
| 0096 | Instrument-specific eligibility in offline replay |
| 0097 | Separate preparation, simulated missed entries and time exits |
| 0098 | Measure technical selection before portfolio limits |
| 0099 | Can a one-bar watch anticipate a sweep? Added by ChatGPT; research and evidence only, no trading rule changed |
| 0100 | Movement capacity, higher frames and loss of structure |
| 0101 | Opportunity generation quality: Added by ChatGPT; research and evidence only, no trading rule changed |
| 0102 | Prospective observations independent of execution (V60) |
| 0103 | Is the original opportunity still available? Added by ChatGPT; research and evidence only, no trading rule changed |
| 0104 | Structural opportunities and chronological selection |
| 0105 | Recorded AI contribution and reassessment: Added by ChatGPT; research and evidence only, no trading rule changed |
| 0106 | Prospective comparison and review journal: Added by ChatGPT; research and evidence only, no trading rule changed |
| 0107 | In-application rolling review: Added by ChatGPT; research and evidence only, no trading rule changed |
| 0108 | Prospective shadow selection and paper filter (V61) |
| 0109 | Testnet or real Delta account chosen in the app (V62) |
| 0110 | Drawdown brake: when the realised balance falls drawdownBrakePct below its best in 90 days (default 5%, 0 = off), Recovery mode halves the risk per trade until half the fall is won back |
| 0111 | Trader-drawn chart levels (V64, owner only, 10 per instrument) |
| 0112 | 1m and 3m chart candles from the analysis feed (Delta builds 3m), no future bars, GET /api/v1/market/candle-source names the candle source |
| 0113 | Testnet trades judged on the real market: second public socket to Delta India feeds ready-trade triggers and the trade manager |
| 0114 | The AI picks scalp, intraday or swing per trade (prompt v13) |
| 0115 | Validate Claude requests, scope repeated rejection pauses and preserve budget controls |
| 0116 | No time stops for any trade (time-stop-bars 0, V67 lets time_stop_at be NULL) |
| 0117 | Date filters on every list of past activity: Latest, Today, Yesterday, 7 days, 30 days or picked dates, as Indian calendar days, filtered in SQL through optional `from` and `to`; a finished trade counts on the day it ended and running trades always show |
| 0118 | No stop is closer than a normal pullback (1.25 average 15m ranges) or 3 times the round-trip costs |
| 0119 | Holiday guard: dates worked out by rule for any year |
| 0120 | Weekend gap prep, gold only: in the last hour before the weekend close no new trade, losing or flat trades closed, winners' stops tightened once |
| 0121 | Scalp to swing: at target 2, when the 1h and 4h charts agree, the last part keeps its break-even stop, gets a further take-profit and trails on the 1h chart |
| 0122 | The AI judges the next support and resistance before any trade |
| 0123 | One calmer look: shared design tokens, one font, live prices in the top bar, Home starts with the numbers and only shows what needs a look, a stop-to-target line for each trade, chart names beside the candles |
| 0124 | The AI's plan drawn right of the newest candle |
| 0125 | Ask the AI under the chart: one small AI call per question from the same facts as the reads, $0.50 a day for questions inside the $5 cap, explains only and never trades, stored with its cost (V70) |
| 0126 | Bitcoin and gold charts side by side on their own page |
| 0127 | Sleep mode, Recovery mode, a good day and thin holidays cut the trade itself to a share of its usual size, whatever the risk setting |
| 0128 | The AI's reads last all day: they come further apart when money runs short instead of stopping (quiet hours first), the stronger model's instructions are cached too, and the daily AI cap goes from $5 to $10 (`TRADEPILOT_AI_DOLLARS_PER_DAY`) |
| 0129 | Every trade names its strategy: a plain name, where the idea came from (AI market read, AI plan made in advance, second try, your adopted strategy) and the AI's reason, worked out from stored facts for old trades too, on every screen and in Telegram |
| 0130 | Multi-day breakouts on Delta testnet beside the AI's trades |
| 0131 | A live dollar price for the AI: euro/dollar beside the dollar index, which Yahoo sends about 30 minutes late, and the age of any late price |
| 0132 | Trading moods: Calm, Balanced or Bold set risk per trade, trades per day, the minimum signal score, good-day protection and Recovery mode together |
| 0133 | Keep the Mac awake while the autopilot is on, with macOS's own `caffeinate` (lid open) |
| 0134 | A second look before entering: when the price reaches a waiting trade the AI checks within ten seconds whether its reason is still there |
| 0135 | Learn from every closed trade: the AI says what went right, what went wrong, the main cause and one lesson |
| 0136 | Up to three adopted strategies per market (scalp, intraday, swing), all running on their own candles beside the AI's reads instead of replacing them |
| 0137 | Test the AI on past markets: random moments after its training data ends, only what was known then, direction and trades each against their own chance, strict about luck, versions of the instructions compared on the same moments |
| 0138 | Size by recent results: a market and trade type whose last 10 closed trades averaged below -0.1R after fees trades at half size until they average +0.1R; never blocks, never sizes up, at most down to a quarter with safety modes |
| 0139 | Every strategy has its own two-word name made from its fingerprint (the animal shows the trade type), shown with its kind on trades, in Telegram and on every screen |
| 0140 | Every live AI read keeps everything the AI was shown (charts, news, order book, dollar, limits) in its own table, so other instructions can later be tested on the same facts |
| 0141 | Test the AI with funding, open interest, the dollar, yields and crude as they were known at past moments |
| 0142 | Test on past signals whether the AI's veto on strategy trades keeps the better ones |
| 0143 | On the testnet, adopted strategies trade without the AI's yes, because its veto blocked 88% of 200 past trades with no sign of keeping the better ones |
| 0144 | On the testnet, where an adopted strategy is in use, the AI looks for its own trades four times less often and a tall candle alone does not start a read, because its own trades lost money in the past tests |
| 0145 | Multi-day trades go with the 50-day trend, stop 1 day range, target twice as far, one on each market |
| 0146 | A sideways strategy on trial, on the testnet: a fixed rule back into a 4-day range, always one contract, closed after a day, one at a time, kept out of the losing streak |
| 0147 | The Strategies page says next to "Passed every check" how earlier picks did in the three months after picking, because on past prices the search's results did not carry on |
| 0148 | A strategy that is new to its place practises for three days without orders, whoever adopted it |
| 0149 | A small loss of the AI no longer halves the next multi-day trend trade; a fixed rule is held to its own last loss |
| 0150 | "Passed every check" also needs a result that the best of all combinations tried would rarely reach by luck |
| 0152 | Telegram heads-up when the price comes near a waiting trade, at most one an hour and 6 a day per market |
| 0153 | Testnet and real results are kept apart everywhere; one account at a time |
| 0154 | Closed trades are checked once more against Delta's fills; only a proven result replaces a wrong one, and the old one is kept |

Each ADR in `docs/adr/` records the context, the alternatives and the consequences.

# Glossary

| Term | Meaning |
|---|---|
| ADR | Architecture Decision Record: a short note on one significant decision and why |
| ATR | Average true range: the average size of recent candles; used to place and trail stops at a distance that fits current volatility |
| Autopilot | Trading mode in which the system places and manages trades without a click from the user |
| ADX | Average directional index: a 0-100 measure of trend strength, used by the regime classifier |
| Bracket order | An entry order sent together with its stop-loss (and target), so the exchange protects the position even if the backend stops |
| Discipline layer | Rules in code that can veto any trade and cannot be loosened until the next daily reset |
| Drawdown | Fall from the highest equity to the lowest point after it |
| Expectancy | Average profit or loss per trade, after costs; must be positive for a strategy to make money over time |
| Funding rate | Periodic payment between long and short holders of a perpetual future; extreme values show a crowded side |
| Open interest | Number of open contracts; rising with price shows new money behind the move |
| Adapter / port | Port: an interface the business code depends on. Adapter: a class that implements it for one technology (here, Delta) |
| Bounded context | A business area with its own model and language; here, one Gradle module |
| C4 model | A way to draw architecture at zoom levels: context, containers, components, code |
| Candle (OHLCV) | Open, high, low, close and volume of an instrument over one time interval |
| Hypertable | TimescaleDB table automatically partitioned by time |
| R:R | Reward-to-risk ratio: distance to target divided by distance to stop-loss |
| SSE | Server-sent events: a one-way stream of events over a long-lived HTTP response |
| Market regime | The kind of market right now: trending, ranging or chaotic; decides which playbook may trade |
| Checklist score | 0-100 score of a signal from weighted pass/fail checks computed by code, shown with ✓/✗ per item |
| Feed lag | Delay between Delta stamping a price and the backend receiving it |
| Paper trading | Trading with test money, here on the Delta testnet, to prove a strategy without risk |
| Shadow mode | The AI trading a simulated copy of the account next to the user's real trades, for comparison |
| Stale price | A price older than 30 seconds; never used for a trading decision |
| Tilt | Emotional, rule-breaking trading after losses or frustration, such as revenge trades |
| What-if report | Weekly replay of the AI's tracked calls in R under other rules (traded or not, conviction, instrument, side, session, exit at Target 1 or 2), with findings only when both sides have 8+ calls; sent Sunday 20:00 IST and read by the nightly review (ADR-0058) |
| Stop guard and re-entry | The AI's stop moved past a nearby swing or round number by a buffer from the market's wicks, used only if the trade still passes every check; one re-entry when a wick took the stop and the price closed back within 30 minutes (ADR-0060) |
| Setup grade | A+ (AI conviction 4+, checklist 75+, 1h/4h trend agreeing) risks the full per-trade risk; any other allowed trade risks half; never above the user's cap or the shared cap (ADR-0064) |
| Day replay | Any past day of one instrument rebuilt on the chart minute by minute, with the AI's plans, triggers, entries, targets and exits, and what each unfired plan would have done (ADR-0066) |
| Opening range | High and low of the first 15 minutes after the London (08:00) or New York (09:30) open; a strong close beyond it is a breakout, a poke beyond and a close back inside is a fake-out (ADR-0074) |
| Protect a good day | Once today's banked profit reaches a share of the balance (2% by default), the rest of the day trades at half size, or stops if the trader chooses (ADR-0072) |
| Swing trail | After target 1 the stop sits just beyond the newest 5-minute swing low (swing high on a short) and only ever tightens (ADR-0073) |
| News spike | The 5-minute candle a high-impact release comes out in, if at least 1.5 times the usual candle; a strong close beyond it is the follow-through, a strong close back past its start the reversal (ADR-0078) |
| Buyers vs sellers | The share of the last 3 minutes' real-market volume where the buyer, or the seller, crossed the spread; 60% or more puts that side in control (ADR-0079) |
| Game plan | The AI's plan written before the London open: per market a lean, key prices and what it will look for if price rises or falls, next to the day's news times and opens (ADR-0080) |
| Shared risk cap | Open trades on markets whose hourly moves over 72 h correlate 0.5 or more, pointing the same way through that link, count as one bet and may risk together at most 1.5 times the per-trade risk; the newer trade is sized down (ADR-0062) |
