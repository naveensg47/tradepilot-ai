package ai.tradepilot.context;

import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Supplies funding rate and open interest per instrument, cached for one minute so the analysis
 * pipeline and every open Instrument detail page share one exchange call.
 *
 * <p>Context is helpful but not essential: when the exchange fails, callers get an empty result and
 * the decision is made without it (and says so), rather than failing the whole analysis.
 */
@Service
public class MarketContextService {

  private static final Logger log = LoggerFactory.getLogger(MarketContextService.class);
  private static final Duration TTL = Duration.ofMinutes(1);

  private final ExchangeGateway exchange;
  private final Clock clock;
  private final Map<String, Cached> cache = new ConcurrentHashMap<>();

  /**
   * @param exchange source of derivatives statistics
   * @param clock time source for cache expiry
   */
  public MarketContextService(ExchangeGateway exchange, Clock clock) {
    this.exchange = exchange;
    this.clock = clock;
  }

  /**
   * Returns the latest funding rate and open interest for one instrument.
   *
   * @param symbol instrument symbol
   * @return the statistics, or empty when the exchange could not be reached
   */
  public Optional<DerivativesStats> derivatives(String symbol) {
    Instant now = clock.instant();
    Cached cached = cache.get(symbol);
    if (cached != null && cached.loadedAt().plus(TTL).isAfter(now)) {
      return Optional.of(cached.stats());
    }
    try {
      DerivativesStats stats = exchange.getDerivativesStats(symbol);
      cache.put(symbol, new Cached(stats, now));
      return Optional.of(stats);
    } catch (ExchangeException e) {
      log.warn(
          "Funding/open interest for {} unavailable ({}): {}",
          symbol,
          e.errorCode(),
          e.getMessage());
      return Optional.empty();
    }
  }

  /** One cache entry. */
  private record Cached(DerivativesStats stats, Instant loadedAt) {}
}
