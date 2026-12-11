package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Fetches candles from the {@link CandleFeed} (the real market by default, ADR-0034) and stores the
 * closed ones. A candle that is still forming is never stored, so downstream analysis only ever
 * sees final data.
 */
@Service
@ConditionalOnMarketDataEnabled
public class CandleIngestor {

  private static final Logger log = LoggerFactory.getLogger(CandleIngestor.class);

  private final CandleFeed feed;
  private final CandleRepository repository;
  private final Clock clock;

  /**
   * @param feed source of candles
   * @param repository candle store
   * @param clock time source used to decide whether a candle has closed
   */
  @Autowired
  public CandleIngestor(CandleFeed feed, CandleRepository repository, Clock clock) {
    this.feed = feed;
    this.repository = repository;
    this.clock = clock;
  }

  /**
   * Reads the trading exchange's candles; for tests written before ADR-0034.
   *
   * @param exchange source of candles
   * @param repository candle store
   * @param clock time source
   */
  public CandleIngestor(ExchangeGateway exchange, CandleRepository repository, Clock clock) {
    this(CandleFeed.exchangeOnly(exchange), repository, clock);
  }

  /**
   * Name of the source candles are read from.
   *
   * @return the feed's name
   */
  public String sourceName() {
    return feed.name();
  }

  /**
   * Loads and stores closed candles with open time in {@code [from, to)}.
   *
   * @param symbol instrument symbol
   * @param timeframe resolution
   * @param from inclusive start
   * @param to exclusive end
   * @return the closed candles that were stored, oldest first
   */
  public List<Candle> ingest(String symbol, Timeframe timeframe, Instant from, Instant to) {
    Instant now = clock.instant();
    List<Candle> closed =
        feed.candles(symbol, timeframe, from, to).stream()
            .filter(candle -> timeframe.isClosed(candle.openTime(), now))
            .toList();
    int written = repository.upsertAll(closed);
    if (!closed.isEmpty()) {
      log.info(
          "Stored {} closed {} {} candle(s) from {} to {}",
          written,
          symbol,
          timeframe.code(),
          closed.getFirst().openTime(),
          closed.getLast().openTime());
    } else {
      log.debug("No closed {} {} candles in [{}, {})", symbol, timeframe.code(), from, to);
    }
    return closed;
  }
}
