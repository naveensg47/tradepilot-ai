# TradePilot AI

AI-assisted trading platform. The AI proposes trades; deterministic risk rules decide. v1 runs on
**Delta Exchange India testnet** with paper money.

Design documents: Architecture/HLD and Technical Design as Word files in [docs/design](docs/design) (diagrams included). Business Requirements (BRD) and the original TDD are kept in the project's Claude workspace.

## Status
**Phase 0 (foundation)**: module structure, Delta REST adapter, BTCUSD candle backfill and candle-close events, CI.
**Phase 1 (live prices)**: Delta WebSocket ticker stream, Redis price cache, `/api/v1/market` REST + SSE stream, first web UI.

## Repository layout
```
backend/    Java / Spring Boot (Gradle). Open this folder in IntelliJ IDEA.
frontend/   React + TypeScript web app (starts in Phase 1). Open this folder in VS Code.
docs/       ADRs, setup guides, per-phase learning notes (shared)
docker-compose.yml, .env.example   local infrastructure and settings (shared)
```

## Backend architecture in one picture
```
backend/app (Spring Boot)  ── assembles ──►  modules/*
                                     ├─ common          domain records + ExchangeGateway port
                                     ├─ exchange-delta  Delta adapter (signing, rate limit, retry)
                                     ├─ marketdata      candle ingest, TimescaleDB, CandleClosedEvent,
                                     │                  live prices -> Redis, TickerUpdatedEvent
                                     ├─ api             /api/v1/market REST + SSE price stream
                                     └─ analysis, signal, tracker, risk, execution, reconciliation,
                                        notification, user, journal   (later phases)
```
A **modular monolith**: one deployable, strict module boundaries. See [docs/adr](docs/adr).

## Tech
Java 21, Spring Boot 4.1, Gradle (Kotlin DSL), PostgreSQL 16 + TimescaleDB, Redis, Flyway,
Resilience4j, ShedLock, JUnit 5, Mockito, WireMock, Testcontainers, GitHub Actions.

## Quick start
```bash
cp .env.example .env          # in the repo root; the backend loads it automatically
docker compose up -d          # Postgres + TimescaleDB, Redis
cd backend && ./gradlew :app:bootRun --args='--spring.profiles.active=local'
curl localhost:8080/actuator/health
curl localhost:8080/api/v1/market/tickers   # live prices (Phase 1)
```
Where to get every key and what goes in `.env`: [docs/setup/credentials.md](docs/setup/credentials.md).

Full walkthrough, including IntelliJ setup: [docs/learning/phase-0.md](docs/learning/phase-0.md).
Live prices: [docs/learning/phase-1.md](docs/learning/phase-1.md).
Try every endpoint from Postman: [docs/api/README.md](docs/api/README.md).

## Coding standards
- Every class and public method has Javadoc; formatting is google-java-format (enforced by Spotless in CI).
- Records for DTOs and events; `BigDecimal` for all prices and money; `Clock` injected, never `Instant.now()`.
- Constructor injection only; our classes are Spring stereotypes (`@Service`, `@Repository`, `@Component`), with `@Bean` only for third-party objects ([ADR-0013](docs/adr/0013-stereotype-annotations-over-bean-methods.md)).
- No business logic in controllers. Every module has its own tests.
- Logging: DEBUG detail, INFO business milestones, WARN recoverable problems, ERROR needs attention. Never log secrets.
- Compiler warnings fail the build (`-Werror`).
- Significant decisions get an ADR in `docs/adr`.
- A PR that adds or changes an endpoint updates the Postman collection in `docs/api` in the same PR.

## Safety
Never commit API keys. Use testnet keys with trade permission only (no withdrawal) and whitelist your IP on Delta.
Not financial advice.
