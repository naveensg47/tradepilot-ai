# ADR-0001: Modular monolith, not microservices

**Status:** Accepted (Phase 0)

## Context
TradePilot needs market data, AI analysis, signals, risk, execution, notifications and user
management. Microservices are popular, so we compared both styles against what this product needs
now: one developer, a v1 on testnet, one instrument, and correctness (no duplicate or unchecked
orders) as the top priority.

## Options

| | Microservices | Modular monolith |
|---|---|---|
| Deployables | ~10 services, each with its own pipeline, config, health | 1 |
| Cross-module call | Network call: can time out, retry, arrive twice | In-process method call or event |
| Risk check + order in one transaction | Needs sagas / outbox across services | One database transaction |
| Local dev | Many containers, Kafka, service discovery | `docker compose up` + run one app |
| Debugging a trade | Distributed tracing across services | One log stream, one correlation id |
| Infra cost | Higher (more containers, broker) | One small EC2 instance |
| Independent scaling | Yes | Not yet (not needed at 1 candle/hour) |

## Decision
Build a **modular monolith**: one Spring Boot deployable (`app`) assembling Gradle modules
(`modules/*`), one per bounded context. Rules that keep it modular:

1. Each module exposes a small public API (interfaces, records, events); internals stay package-private where practical.
2. Modules depend on `common` and on each other's interfaces only, never on another module's implementation classes.
3. Modules talk through interfaces and Spring application events (for example `CandleClosedEvent`).
4. Only `exchange-delta` talks to the exchange, and only `app` knows about all modules.

## Consequences
- Fast to build and debug; the risk engine can run in the same transaction as order creation.
- If one part needs to scale (for example market-data streaming for many instruments), it can be
  split out: its events become Kafka topics (`candle-closed`, `signal-created`, `order-requested`)
  without rewriting business logic. That is the v2 path in the TDD.
- Discipline is needed to keep boundaries clean; Gradle module dependencies enforce most of it at compile time.
