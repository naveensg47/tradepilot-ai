package ai.tradepilot.common.exchange;

import java.math.BigDecimal;
import java.time.Instant;

/** Both sides from one raw message on one connected venue. For reporting only. */
public record ObservedQuote(
    ExchangeVenue venue,
    String symbol,
    String source,
    BigDecimal bid,
    BigDecimal ask,
    Instant exchangeAt,
    Instant receivedAt) {}
