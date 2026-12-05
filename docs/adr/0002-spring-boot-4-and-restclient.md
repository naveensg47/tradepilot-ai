# ADR-0002: Spring Boot 4 and blocking RestClient on virtual threads

**Status:** Accepted (Phase 0). Updates TDD section 3 ("Spring Boot 3", "Spring WebClient").

## Context
The TDD named Spring Boot 3 and the reactive WebClient. By December 2026 Spring Boot 4.x is the
current line, and new projects should start on a supported major version. Java 21 also gives us
virtual threads, which make simple blocking code scale for I/O-heavy work.

## Decision
- Spring Boot **4.1.x** (Spring Framework 7, Jackson 3). Not the newest 4.2.0, which was only two weeks old.
- Spring **RestClient** (synchronous) with the JDK HttpClient, and `spring.threads.virtual.enabled=true`.

## Alternatives
- Spring Boot 3.5: familiar, but reaching end of open-source support; we would migrate within months.
- WebClient (reactive): powerful, but every caller must become reactive (`Mono`/`Flux`), which is harder to read, test and debug. At one request per candle we gain nothing from it.

## Consequences
- Code reads top to bottom like ordinary Java; stack traces are meaningful.
- Jackson 3 lives in the `tools.jackson` package (annotations stay in `com.fasterxml.jackson.annotation`).
