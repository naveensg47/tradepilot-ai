---
title: "TradePilot AI"
subtitle: "Architecture and High-Level Design (HLD)"
author: "Naveen (owner) · prepared with Claude"
date: "Version 1.1 · 7 December 2026"
---

# Document control

| Field | Value |
|---|---|
| Document | Architecture and High-Level Design (HLD) |
| Version | 1.1 (Phases 0 and 1 built; roadmap re-sequenced for autonomous trading, ADR-0014, ADR-0015 and ADR-0020) |
| Owner | Naveen |
| Status | Draft for review |
| Companion documents | Technical Design (low-level design): `TradePilot-Technical-Design.docx`; UI sitemap and wireframes: `TradePilot-UI-Sitemap-Wireframes.docx`; Business Requirements (BRD) and original Technical Design Document (TDD) v1.0 in the project workspace; decisions in `docs/adr/` |
| Diagram sources | `docs/design/diagrams/*.mmd` (Mermaid). Regenerate with `docs/design/tools/build-docs.sh` |

**How to read this document.** The HLD answers *what the system is made of and how the parts work together*. It stays above class level. The Technical Design document answers *how each part is built* (classes, configuration, protocols, tests). Every diagram is drawn from a text source in the repository, so diagrams change in the same pull request as the code they describe.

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
| News and sentiment feeds | Headlines, per-coin news sentiment, market-wide fear and greed | HTTPS behind a `NewsSource` port; free providers first, chosen by ADR in Phase 3 | Phase 3 |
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
| `context` | Market context for each decision: funding rate and open interest (Phase 2), news, sentiment and the economic calendar behind swappable ports (Phase 3) | Funding and OI built (2a); rest Phase 3 |
| `analysis` | Indicators (ta4j), market regime classifier, market snapshot plus context, Claude call, output validation; also re-judges open trades at each candle close; regime playbooks (Phase 3) | Built (2a); trade re-judging by opposite signal in 2c (ADR-0026), playbooks 3 |
| `signal` | Entry, stop-loss and targets by code, reward-to-risk filter, confidence, signal creation; stores skipped setups with the reason | Built (2a) |
| `tracker` | Follows each signal as a paper trade on live prices (entry window, targets, stop, time stop), results in R, candle replay after downtime (ADR-0019) | Built (2a) |
| `risk` | Discipline layer (daily loss lockout, trade caps, cooldown, no size-up after a loss, event blackout, delayed loosening), pre-trade checks, position sizing, kill switch; tilt detector for manual trades (Phase 4) | Position sizing built (2a); rest 2b |
| `execution` | Autopilot: fan-out by trading mode, bracket orders, idempotent client order ids; trade manager (partial exit, break-even, ATR trailing stop, time stop, early exit); optional approvals | Bracket orders, trading modes and audit log built in 2c (ADR-0024); trade manager built in 2c (ADR-0026); approvals Phase 4 |
| `reconciliation` | Syncs orders and positions with the exchange at startup and every 20 seconds (fills, expiries, exits with fees); a mismatch pauses the account | Built in 2c (ADR-0024) |
| `backtest` | Replays stored candles through the same signal, discipline and trade-manager code with simulated fills and fees; strategy versions and their results; the simulated broker is reused by shadow mode | Phase 3 |
| `notification` | Telegram bot (alerts, kill switch command, optional approvals), in-app notifications; preferences, quiet hours | Phase 4 |
| `user` | Accounts, authentication (built in the security baseline), 2FA, encrypted exchange keys, preferences | Auth built; rest Phase 4 |
| `journal` | Immutable audit log (from Phase 2), daily AI debrief (Phase 3), trade journal, P&L, performance scorecard, go-live gate, shadow-mode comparison (Phase 5) | Audit 2; debrief 3; reports and shadow 5 |
| `app` | Spring Boot entry point; wires all modules; holds `application.yml` and Flyway migrations | Built |

**Dependency rules.** Every module may depend on `common`. `risk` depends on no trading module, so nothing can bypass it by calling around it: `execution` must call `risk` before every order, and an architecture test enforces that the order-placing port is only used from `execution`. A module may depend on another module's public interfaces and events, never on its implementation classes. Only `exchange-delta` talks to the exchange. Only `app` knows about every module.

# Key runtime flows

## Candle close detection (Phase 0)

The analysis pipeline runs once per closed candle. A scheduled watcher polls every 15 seconds, backfills any gap from Delta's REST API, stores only closed candles and publishes `CandleClosedEvent` for the freshly closed one. ShedLock guarantees that only one instance polls when several run. The same code heals itself after downtime (ADR-0004).

![Candle close detection](../diagrams/06-candle-close-sequence.png){width=100%}

## Live prices to the browser (Phase 1)

At startup the backend seeds prices over REST, then opens one WebSocket to Delta and subscribes to the ticker channel. Each tick is stored in Redis (latest value only, 10-minute expiry) and republished as an in-process event; the SSE broadcaster pushes it to every open browser. A watchdog replaces any connection that is silent for 35 seconds, with exponential backoff and jitter. Prices older than 30 seconds are flagged `stale` to every reader (ADR-0007, ADR-0008).

![Live price flow](../diagrams/05-live-price-sequence.png){width=100%}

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
| Risk per trade | 0.5% of equity (hard cap 1%) | Size is computed from the stop distance |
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

**Signal candle size, target check and AI budget (ADR-0025).** Candles of 15 minutes, 1 hour and 4 hours are all stored; each instrument's signals use the size chosen in Settings › Signals (BTC 15m, gold 1h by default, table `signal_timeframe`), and the pipeline ignores closes of the other sizes. The target check replays 90 days of stored candles, without AI calls, to show how often the trader's own point target (BTC 200, gold 8) came before the code's stop on each candle size and on the AI's real signals. Claude's cost is capped in dollars per UTC day (default $5) from the tokens on each answer; the cap reads today's spend from `analysis_run` after a restart, and a refused call is recorded as `AI_BUDGET_EXHAUSTED`.
