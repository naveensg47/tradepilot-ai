# ADR-0003: Exchange access through a port and adapters (hexagonal architecture)

**Status:** Accepted (Phase 0)

## Context
v1 trades on Delta Exchange; Zerodha follows later. Business logic (market data, risk, execution)
must not be rewritten for each broker, and must be testable without a real exchange.

## Decision
- `common` defines the **port**: `ExchangeGateway` plus exchange-neutral records (`Candle`, `OrderRequest`, `ExchangeOrder`, ...) and exceptions (`ExchangeRateLimitedException`, `ExchangeAuthException`, ...).
- `exchange-delta` is an **adapter** implementing the port. Delta's JSON shapes (`dto` package) never leave the module; `DeltaMapper` converts them.
- Inside the adapter, `DeltaRestClient` does transport concerns (signing, rate limiting, retries, error translation) and `DeltaExchangeGateway` does API semantics (paging, caching, mapping).

## Consequences
- A `ZerodhaGateway` can be added as another adapter; callers do not change.
- Unit tests mock `ExchangeGateway`; adapter tests use WireMock to pin Delta's wire contract.
- Order placement is never retried inside the adapter, because a timeout does not prove the order
  failed. Safe retries come later via deterministic client order ids and reconciliation (TDD 10.2).
