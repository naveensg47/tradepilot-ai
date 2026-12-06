# ADR-0013: Stereotype annotations over `@Bean` factory methods

**Status:** Accepted. Supersedes the wiring style used in Phase 0 and Phase 1.

## Context
Phase 0 and Phase 1 created every Spring bean in small `@Configuration` classes with `@Bean`
methods (`MarketDataConfiguration`, `LivePriceConfiguration`, `DeltaExchangeConfiguration`,
`MarketApiConfiguration`, `UserConfiguration`). The idea was to keep business classes free of
Spring annotations. In practice it meant two places to read for each class, a configuration file
to update for every new constructor argument, and a style that differs from most Spring code
Naveen will read elsewhere. Naveen's rule (2026-12-06): use stereotypes unless a `@Bean` is
really needed.

## Decision
- **Our own classes are stereotypes**, found by component scanning of `ai.tradepilot`:
  `@Service` for use cases (`AuthService`, `CandleIngestor`, `LivePriceService`), `@Repository`
  for storage (`JdbcCandleRepository`, `JdbcUserRepository`, `RedisLatestPriceStore`, ...),
  `@Component` for other building blocks (`DeltaExchangeGateway`, `DeltaWebSocketStream`,
  `CandleCloseWatcher`, `LivePriceFeed`, `PriceStreamBroadcaster`, `AccessTokenIssuer`),
  `@RestController` for HTTP.
- **`@Bean` only when necessary**: for third-party objects we cannot annotate, or that need a
  builder before use. Today: `Clock` and ShedLock's `LockProvider` (`PlatformConfiguration`), the
  JWT key, encoder, decoder, password encoder and authority converter (`AuthConfiguration`), and
  the `SecurityFilterChain` (`SecurityConfiguration`).
- **Constructor injection only.** When a class needs a convenient constructor for Spring and a
  more explicit one for tests (for example `DeltaRestClient`, which builds its HTTP client, rate
  limiter and retry from settings), the Spring one is marked `@Autowired` and the test one stays.
- **Feature switches are composed annotations** (`@ConditionalOnMarketDataEnabled`,
  `@ConditionalOnLivePricesEnabled`) so a condition is written once, not repeated per class.
- **`@ConfigurationProperties` records are registered by `@ConfigurationPropertiesScan`** on
  `TradePilotApplication`, instead of `@EnableConfigurationProperties` on each configuration class.

## Alternatives
- **Keep `@Bean` wiring everywhere**: framework-free classes and all wiring visible in one file
  per module, but more code, an extra file to touch on every change, and less familiar.
- **Programmatic bean registration (`BeanRegistrar`, Spring 7)**: powerful for dynamic cases; far
  more than this app needs.

## Consequences
- Adding a dependency to a class is a constructor change only.
- Which beans exist is decided by scanning, so a class in `ai.tradepilot` with a stereotype is
  always registered (unless its condition is off). Tests that need a narrow context use slices
  (`@WebMvcTest`) or `@Import` explicitly.
- Unit tests are unchanged: they still call constructors directly with fakes or mocks.
- Generic third-party types (`RestClient`, Resilience4j `Retry`) are not exposed as beans, so a
  future second HTTP client (Claude API, Telegram) cannot be injected into the wrong place.
