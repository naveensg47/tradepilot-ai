---
title: "TradePilot AI"
subtitle: "Architecture and High-Level Design (HLD)"
author: "Naveen (owner) · prepared with Claude"
date: "Version 1.0 · 5 December 2026"
---

# Document control

| Field | Value |
|---|---|
| Document | Architecture and High-Level Design (HLD) |
| Version | 1.0 (covers Phase 0 built, Phase 1 in review, Phases 2+ planned) |
| Owner | Naveen |
| Status | Draft for review |
| Companion documents | Technical Design (low-level design): `TradePilot-Technical-Design.docx`; UI sitemap and wireframes: `TradePilot-UI-Sitemap-Wireframes.docx`; Business Requirements (BRD) and original Technical Design Document (TDD) v1.0 in the project workspace; decisions in `docs/adr/` |
| Diagram sources | `docs/design/diagrams/*.mmd` (Mermaid). Regenerate with `docs/design/tools/build-docs.sh` |

**How to read this document.** The HLD answers *what the system is made of and how the parts work together*. It stays above class level. The Technical Design document answers *how each part is built* (classes, configuration, protocols, tests). Every diagram is drawn from a text source in the repository, so diagrams change in the same pull request as the code they describe.

**Legend used in all diagrams.** Dark blue boxes are built. Dashed grey boxes are planned for a later phase. Orange marks the shared core (`common`).

# Purpose and scope

TradePilot AI is an AI-assisted trading platform. An AI model reads the market once per closed candle and proposes trade setups; deterministic code computes stop-loss and targets, a risk engine decides, and only then can an order reach the exchange. Version 1 trades on the **Delta Exchange India testnet** with paper money.

In scope for this document: the system context, the runtime containers, the backend modules, the main runtime flows, data, deployment and the cross-cutting concerns (security, reliability, observability). Out of scope: trading strategy details, per-class design (see the Technical Design document) and the web UI's pages and wireframes (see the UI Sitemap document).

# Goals, constraints and design principles

## Goals

- Show live prices and a clear view of the market (Phase 1).
- Produce explainable trade signals once per candle close per instrument (Phase 2).
- Execute only trades that pass every risk rule, with a full audit trail (later phases).
- Be a learning project: every part is small, documented and testable.

## Constraints

- One developer; zero spend until the foundation is done (open-source and free tiers only).
- Instruments for v1: Bitcoin (`BTCUSD`) and gold (`XAUTUSD`, the Tether Gold perpetual, because Delta India lists no `XAUUSD`). The list is configuration (`tradepilot.marketdata.live.symbols`); more indexes come later.
- Delta Exchange first; Zerodha later, without rewriting business logic.
- Correctness over speed: no duplicate orders, no unchecked orders. Latency target is under 10 seconds from candle close to alert (NFR-05), not milliseconds.

## Design principles

| Principle | What it means in practice |
|---|---|
| Risk engine has the final say | The AI proposes; deterministic code decides. No path to the exchange bypasses risk checks. |
| AI for judgment, code for numbers | Claude classifies the setup and explains it; stop-loss and targets are calculated by code. |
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
| Delta Exchange India | Market data and order execution | REST `/v2` (HMAC-SHA256 signed for private calls) and WebSocket `v2/ticker` | Phase 0 (REST), Phase 1 (WebSocket) |
| Claude API | Classify the market setup and explain it | HTTPS, JSON output validated against a schema | Planned |
| Telegram Bot API | Alerts and approve/reject buttons | HTTPS Bot API | Planned |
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
| Web app | React 19, TypeScript, Vite, Tailwind, TanStack Query, TradingView Lightweight Charts | Shows live prices and charts now; later signals, settings, approvals and journal. Talks only to the backend's `/api/v1`. |
| Backend | Java 21, Spring Boot 4.1 (Spring MVC on virtual threads), Gradle | All business logic: market data, analysis, signals, risk, execution, notifications, users. Exposes REST and a server-sent event (SSE) stream. |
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
| `api` | REST controllers and the SSE price stream under `/api/v1`; later all user-facing endpoints and security configuration | Built (market endpoints) |
| `analysis` | Indicators (ta4j), market snapshot, Claude call, output validation | Planned |
| `signal` | Stop-loss and targets by code, reward-to-risk filter, confidence, signal creation | Planned |
| `tracker` | Moves each signal through its lifecycle using live prices | Planned |
| `risk` | Platform and per-user limits, pre-trade checks, daily loss lockout, kill switch | Planned |
| `execution` | Per-user fan-out by mode, approvals, bracket orders, idempotent client order ids | Planned |
| `reconciliation` | Syncs orders and positions with the exchange every minute and at startup | Planned |
| `notification` | Telegram bot, in-app notifications; preferences, quiet hours, caps | Planned |
| `user` | Accounts, authentication, 2FA, encrypted exchange keys, preferences | Planned |
| `journal` | Immutable audit log, trade journal, P&L | Planned |
| `app` | Spring Boot entry point; wires all modules; holds `application.yml` and Flyway migrations | Built |

**Dependency rules.** Every module may depend on `common`. A module may depend on another module's public interfaces and events, never on its implementation classes. Only `exchange-delta` talks to the exchange. Only `app` knows about every module.

# Key runtime flows

## Candle close detection (Phase 0)

The analysis pipeline runs once per closed candle. A scheduled watcher polls every 15 seconds, backfills any gap from Delta's REST API, stores only closed candles and publishes `CandleClosedEvent` for the freshly closed one. ShedLock guarantees that only one instance polls when several run. The same code heals itself after downtime (ADR-0004).

![Candle close detection](../diagrams/06-candle-close-sequence.png){width=100%}

## Live prices to the browser (Phase 1)

At startup the backend seeds prices over REST, then opens one WebSocket to Delta and subscribes to the ticker channel. Each tick is stored in Redis (latest value only, 10-minute expiry) and republished as an in-process event; the SSE broadcaster pushes it to every open browser. A watchdog replaces any connection that is silent for 35 seconds, with exponential backoff and jitter. Prices older than 30 seconds are flagged `stale` to every reader (ADR-0007, ADR-0008).

![Live price flow](../diagrams/05-live-price-sequence.png){width=100%}

## Signal pipeline (target design, planned)

One analysis runs per instrument per candle close. A valid setup becomes a signal with code-computed levels; the signal then fans out to every user and each user's order must pass the risk engine. Every branch, including rejections, is written to the database so any outcome can be explained.

![Signal pipeline (planned)](../diagrams/07-signal-pipeline.png){width=100%}

# Data architecture

## Stores and what lives where

| Store | Data | Lifetime | Why here |
|---|---|---|---|
| PostgreSQL (TimescaleDB hypertable) | `candle`: OHLCV per symbol, timeframe, open time | Permanent | Time-series queries with plain SQL; automatic time partitioning (30-day chunks) |
| PostgreSQL | `shedlock`: lock rows for scheduled jobs | Short | Single runner across instances, no extra infrastructure |
| PostgreSQL (planned) | Users, credentials (encrypted), risk profiles, analysis runs, signals, decisions, orders, fills, notifications, positions | Permanent, audit tables append-only | Transactions and constraints (for example unique client order id) |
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
| dev | Integration and paper trading | Delta testnet | AWS ap-south-1: one EC2 with Docker Compose, RDS PostgreSQL | Planned |
| prod (v2) | Live users | Delta production | AWS ap-south-1: static egress IP (whitelisted on Delta), Multi-AZ RDS, ElastiCache, Secrets Manager / KMS | Planned |

# Cross-cutting concerns

## Security

| Area | Design |
|---|---|
| Secrets | Never in the repository. Local: `.env` (git-ignored). Deployed: AWS Secrets Manager, injected as environment variables. Logs never contain keys, tokens or signatures. |
| Exchange keys | Trade-permission keys only (no withdrawal) and IP whitelisting on Delta. User keys will be envelope-encrypted (AWS KMS data key, AES-256-GCM) and decrypted in memory only at order time. |
| User access | Spring Security with short-lived JWT access tokens, rotating refresh tokens, TOTP 2FA and rate-limited login (arrives with the `user` module). Market data endpoints are public until then; the SSE stream is capped at 100 connections. |
| Transport | HTTPS everywhere outside the host; Delta private calls signed with HMAC-SHA256 over method, timestamp, path, query and body. |
| Supply chain | Compiler warnings fail the build today. Planned: Dependabot updates and OWASP dependency check in CI. |

## Reliability

- **Idempotent orders:** client order id = hash(user, signal, leg) with a unique constraint; order placement is never blindly retried, because a timeout does not prove failure.
- **Outbox pattern** (planned): decisions and orders are written in the same transaction as an outbox row and sent after commit.
- **Reconciliation:** every 60 seconds and on startup; mismatches alert and pause that user's trading.
- **Self-healing data:** candle gaps are backfilled on the next poll; the WebSocket reconnects with backoff, and a generation counter ignores callbacks from replaced connections.
- **Fail safe:** on stale data, exchange errors or AI outage the system stops opening new trades; bracket orders already on the exchange keep protecting open positions.

## Observability

- **Logs:** levelled (DEBUG detail, INFO milestones, WARN recoverable, ERROR needs attention), with a `correlationId` per flow; JSON (ECS) format in deployed environments via the `json-logs` profile.
- **Metrics and health:** Spring Actuator (`/actuator/health`, `/actuator/prometheus`) with Micrometer; dashboards and alerts in Prometheus/Grafana later.
- **Business health (later):** AI cost per day, signals created, risk rejections by reason, WebSocket reconnects, reconciliation mismatches.

## Performance and scale

v1 handles a handful of instruments at 15-minute or 1-hour candles: about one analysis per instrument per hour and a few price ticks per second. One small instance is enough. Virtual threads let simple blocking code handle many concurrent I/O calls (ADR-0002).

# Evolution path

1. **More brokers:** add a `exchange-zerodha` adapter implementing `ExchangeGateway` and `MarketDataStream`.
2. **Several app instances:** move SSE fan-out to Redis Pub/Sub behind the existing events; ShedLock already guarantees single runners.
3. **Split services (v2), only if load demands:** `marketdata`, `analysis` and `execution` become services; in-process events become Kafka topics (`candle-closed`, `signal-created`, `order-requested`) without rewriting business logic.

# Phase roadmap and status

| Phase | Scope | Status |
|---|---|---|
| 0: Foundation | Module structure, Delta REST adapter, candle backfill and close events, CI | Done (PR 1 merged) |
| 1: Live prices | Delta WebSocket, Redis cache, REST + SSE API; first web UI with live price cards and chart | In review (PR 2 backend, PR 3 frontend) |
| 2 and later | Analysis and signals (indicators, Claude, levels, tracker), then users and security, risk engine, approvals, execution, reconciliation, journal and AWS deployment. Order and scope follow the phase plan. | Planned |

# Architecture decisions

| ADR | Decision |
|---|---|
| 0001 | Modular monolith, not microservices |
| 0002 | Spring Boot 4 and blocking RestClient on virtual threads |
| 0003 | Exchange access through a port and adapters (hexagonal) |
| 0004 | Detect candle closes by REST polling |
| 0005 | Gradle (Kotlin DSL) over Maven |
| 0006 | Git workflow: master, feature branches, reviewed pull requests |
| 0007 | Live prices from Delta's WebSocket, cached in Redis (Phase 1, in review) |
| 0008 | Server-sent events to push prices to the web UI (Phase 1, in review) |
| 0011 | Web UI: one app shell with a left sidebar and URL routes (proposed) |

Each ADR in `docs/adr/` records the context, the alternatives and the consequences.

# Glossary

| Term | Meaning |
|---|---|
| ADR | Architecture Decision Record: a short note on one significant decision and why |
| Adapter / port | Port: an interface the business code depends on. Adapter: a class that implements it for one technology (here, Delta) |
| Bounded context | A business area with its own model and language; here, one Gradle module |
| C4 model | A way to draw architecture at zoom levels: context, containers, components, code |
| Candle (OHLCV) | Open, high, low, close and volume of an instrument over one time interval |
| Hypertable | TimescaleDB table automatically partitioned by time |
| R:R | Reward-to-risk ratio: distance to target divided by distance to stop-loss |
| SSE | Server-sent events: a one-way stream of events over a long-lived HTTP response |
| Stale price | A price older than 30 seconds; never used for a trading decision |
