# Phase 0 learning guide: the foundation

Phase 0 builds the skeleton every later phase hangs off: the module structure, the exchange
client, candle storage and the "a candle just closed" trigger. No AI and no real trading yet.

## 1. What got built, in the order to read it

| Step | Where | What to look at |
|---|---|---|
| 1 | `backend/settings.gradle.kts`, `backend/buildSrc/`, `backend/gradle/libs.versions.toml` | How a multi-module build is declared; one **convention plugin** gives every module the same Java version, compiler flags, formatting and test setup |
| 2 | `modules/common` | The **domain model** (`Candle`, `OrderRequest`, ...) and the **port** `ExchangeGateway` |
| 3 | `modules/exchange-delta` | The **adapter**: `DeltaSigner` -> `DeltaRestClient` -> `DeltaExchangeGateway` |
| 4 | `modules/marketdata` | `CandleCloseWatcher` -> `CandleIngestor` -> `JdbcCandleRepository`, then `CandleClosedEvent` |
| 5 | `app` | `TradePilotApplication`, `PlatformConfiguration`, `application.yml`, Flyway SQL in `db/migration` |
| 6 | tests in each module | How each layer is tested without a real exchange |

## 2. Concepts and patterns used (and why)

**Modular monolith** ([ADR-0001](../adr/0001-modular-monolith.md)). One deployable, many Gradle
modules. Gradle refuses to compile `marketdata` code that imports `exchange-delta` classes, because
`marketdata` does not depend on it. The boundaries are enforced by the build, not by good intentions.

**Hexagonal architecture / ports and adapters** ([ADR-0003](../adr/0003-exchange-port-and-adapter.md)).
`ExchangeGateway` is the port. `DeltaExchangeGateway` is the adapter. `marketdata` only knows the
port, which is why `CandleCloseWatcherTest` can use a Mockito mock instead of Delta.

**Dependency inversion and constructor injection.** Classes receive collaborators through their
constructor (`CandleIngestor(ExchangeGateway, CandleRepository, Clock)`). No `new` of collaborators,
no field injection. (Phase 0 wired these with small `@Configuration` classes; since ADR-0013 they
are `@Service`/`@Repository`/`@Component` classes found by component scanning.) Tests still call
the constructor directly, so classes stay easy to unit test without starting Spring.

**Repository pattern.** `CandleRepository` hides SQL behind an interface. `JdbcCandleRepository`
uses plain JDBC with batch upserts: simple, fast for time-series inserts, and the SQL is visible.

**Immutable records + validation in constructors.** `OrderRequest` rejects a LIMIT order without a
price or a client order id longer than 32 characters, so a bad order can never reach the adapter.

**Money is `BigDecimal`, columns are `NUMERIC`.** `0.1 + 0.2 != 0.3` in floating point; that is
unacceptable for prices and P&L.

**Inject the `Clock`.** Nothing calls `Instant.now()` directly. Tests pass a fixed clock, so
"has this candle closed?" is deterministic.

**Resilience.** `DeltaRestClient` combines a client-side **rate limiter** (stay under Delta's quota)
and **retry with exponential backoff** (honouring `X-RATE-LIMIT-RESET` on HTTP 429). Only idempotent
calls (GET, cancel) are retried. Placing an order is never retried blindly: if the request timed out,
the order may exist, and a retry could double the position.

**Fail-safe scheduling.** `CandleCloseWatcher.poll()` catches every exception and logs it, so one
bad poll never kills the scheduler. ShedLock (a row in the `shedlock` table) ensures only one
instance runs the job.

**Database migrations (Flyway).** Schema changes are versioned SQL files (`V1__`, `V2__`) applied
at startup. Never edit an applied migration; add a new one.

**Logging levels.** DEBUG: per-request detail (`Delta GET ... -> 200 in 85 ms`). INFO: business
milestones (`Candle closed`, `Order accepted`). WARN: something recoverable (retry, rate limit, stale
data). ERROR: needs attention (auth failure, poll failed). Each poll sets a `correlationId` in the
MDC, which appears in every log line of that poll. Secrets are never logged; `DeltaCredentials`
and `DeltaProperties` mask them in `toString()`.

## 3. How a candle flows through the system

1. Every 15 s `CandleCloseWatcher.poll()` runs (ShedLock held, correlation id set).
2. It asks `CandleRepository` for the newest stored candle and computes which candle *should* have closed (`Timeframe.lastClosedOpenTime`).
3. If behind, `CandleIngestor` calls `ExchangeGateway.getCandles(...)`.
4. `DeltaExchangeGateway` pages through Delta in chunks of 2000, via `DeltaRestClient` (rate limit, retry, error mapping).
5. Only closed candles are upserted into the `candle` hypertable.
6. If the newest closed candle arrived, a `CandleClosedEvent` is published. Phase 2's analysis module will listen to it.

## 4. Testing strategy

| Test | Kind | Teaches |
|---|---|---|
| `DeltaSignerTest` | Unit | Signature checked against an independently computed HMAC (Python), not against our own code |
| `DeltaExchangeGatewayTest` | Contract (WireMock) | Exact request JSON, headers, paging, 429 retry, "POST is never retried", error mapping |
| `CandleCloseWatcherTest` | Unit (Mockito, fixed clock) | Backfill vs. live close, event only for fresh candle, failures swallowed |
| `JdbcCandleRepositoryIT` | Integration (Testcontainers) | Real TimescaleDB, real Flyway migrations, exact decimals |
| `DeltaTestnetSmokeTest` | End-to-end (opt-in) | Real testnet: read data, place a far-away limit order, cancel it |

## 5. Run and explore it

### Prerequisites
JDK 21, Docker Desktop, Git. IntelliJ IDEA for the backend (VS Code is for the frontend later).

### IntelliJ IDEA
1. **File > Open** the `backend` folder and choose "Open as Gradle project". IntelliJ uses the Gradle wrapper.
2. **Settings > Build Tools > Gradle**: set Gradle JVM to 21.
3. Install the **google-java-format** plugin and enable it, or run `./gradlew spotlessApply` before committing (CI runs `spotlessCheck`).
4. Start infrastructure: `docker compose up -d` (Postgres + TimescaleDB on 5432, Redis on 6379).
5. Copy `.env.example` to `.env` **in the repository root** and add your Delta **demo/testnet** key (steps in [credentials.md](../setup/credentials.md)). The backend loads the root `.env` by itself, IntelliJ included.
6. Run `TradePilotApplication` with active profile `local` (DEBUG logs for our code).
7. Check http://localhost:8080/actuator/health, and watch the log: you should see the 30-day backfill, then `Candle closed: BTCUSD 1h ...` a few seconds after each hour.
8. Inspect data: IntelliJ **Database** tool window -> PostgreSQL, `localhost:5432`, db/user/password `tradepilot`. Try `SELECT * FROM candle ORDER BY open_time DESC LIMIT 5;`

### Useful commands (run from `backend/`)
```bash
./gradlew build                                  # compile, format check, all tests
./gradlew :modules:exchange-delta:test           # one module's tests
./gradlew spotlessApply                          # auto-format
./gradlew :modules:exchange-delta:testnetSmoke   # real testnet check (needs DELTA_API_KEY/SECRET)
docker compose --profile app up -d --build       # from the repo root: run the whole stack in containers
```

### Exercises to cement it
1. Set a breakpoint in `CandleCloseWatcher.checkForClosedCandle` and step through one poll.
2. Change `tradepilot.marketdata.timeframes` to just `15m` and watch events every 15 minutes (since ADR-0025 the app stores 15m, 1h and 4h together).
3. Add a test to `DeltaExchangeGatewayTest` for a 500 error on `getTicker` that succeeds on retry.
4. Write a tiny `@EventListener` for `CandleClosedEvent` in `app` that logs the candle. That is exactly how Phase 2 will plug in.

## 6. What comes next (Phase 1)
WebSocket live prices with Redis price cache, confirming Delta's India WebSocket URLs, and the
first parts of the signal module (indicators and level calculation).
