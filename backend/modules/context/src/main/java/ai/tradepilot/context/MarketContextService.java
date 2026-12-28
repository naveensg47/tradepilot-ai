package ai.tradepilot.context;

import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.RealMarketStatsSource;
import ai.tradepilot.context.inputs.MarketInputs;
import ai.tradepilot.context.news.NewsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Supplies the market context for each decision: funding rate and open interest per instrument,
 * read from the real market wherever orders go (ADR-0169) and cached for one minute so the analysis
 * pipeline and every open Instrument detail page share one exchange call, and news, sentiment and
 * upcoming events (ADR-0028), read from in-memory feed data, and the live market inputs (ADR-0047):
 * order book, dollar, yields, crude and news alerts.
 *
 * <p>Context is helpful but not essential: when the exchange fails, callers get an empty result and
 * the decision is made without it (and says so), rather than failing the whole analysis.
 */
@Service
public class MarketContextService {

  private static final Logger log = LoggerFactory.getLogger(MarketContextService.class);
  private static final Duration TTL = Duration.ofMinutes(1);

  private final RealMarketStatsSource realMarket;
  private final NewsService news;
  private final MarketInputs inputs;
  private final Clock clock;
  private final Map<String, Cached> cache = new ConcurrentHashMap<>();

  /**
   * @param realMarket source of derivatives statistics
   * @param news headlines, Fear and Greed and upcoming events
   * @param clock time source for cache expiry
   */
  public MarketContextService(RealMarketStatsSource realMarket, NewsService news, Clock clock) {
    this(realMarket, news, null, clock);
  }

  /**
   * @param realMarket source of derivatives statistics
   * @param news headlines, Fear and Greed and upcoming events
   * @param inputs live market inputs (ADR-0047), or {@code null} for none
   * @param clock time source for cache expiry
   */
  @Autowired
  public MarketContextService(
      RealMarketStatsSource realMarket, NewsService news, MarketInputs inputs, Clock clock) {
    this.realMarket = realMarket;
    this.news = news;
    this.inputs = inputs;
    this.clock = clock;
  }

  /**
   * The live market inputs for one instrument as plain lines (ADR-0047). Never fails: on any error
   * the read goes ahead without them.
   *
   * @param symbol instrument symbol
   * @return the lines, or an empty string
   */
  public String marketInputs(String symbol) {
    if (inputs == null) {
      return "";
    }
    try {
      return inputs.describe(symbol);
    } catch (RuntimeException e) {
      log.warn("Market inputs for {} unavailable: {}", symbol, e.getMessage());
      return "";
    }
  }

  /**
   * Returns the latest funding rate and open interest for one instrument.
   *
   * @param symbol instrument symbol
   * @return the statistics, or empty when the real market could not be reached
   */
  public Optional<DerivativesStats> derivatives(String symbol) {
    Instant now = clock.instant();
    Cached cached = cache.get(symbol);
    if (cached != null && cached.loadedAt().plus(TTL).isAfter(now)) {
      return Optional.of(cached.stats());
    }
    try {
      DerivativesStats stats = realMarket.stats(symbol);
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

  /**
   * Returns the news around one instrument now. Never fails: on any error the decision is made
   * without news, and the prompt says so.
   *
   * @param symbol instrument symbol
   * @return headlines, Fear and Greed and upcoming events, possibly empty
   */
  public MarketNews news(String symbol) {
    try {
      return news.forSymbol(symbol);
    } catch (RuntimeException e) {
      log.warn("News for {} unavailable: {}", symbol, e.getMessage());
      return MarketNews.none();
    }
  }

  /** One cache entry. */
  private record Cached(DerivativesStats stats, Instant loadedAt) {}
}
