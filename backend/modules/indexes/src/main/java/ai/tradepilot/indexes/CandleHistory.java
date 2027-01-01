package ai.tradepilot.indexes;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The longest candle history there is (ADR-0201): what was stored before plus what the free feed
 * still has. Every use stores the days that are over, so the history of short candles grows beyond
 * the 60 days of the feed.
 */
@Service
public class CandleHistory {

  private static final Logger log = LoggerFactory.getLogger(CandleHistory.class);

  /** A gap shorter than this is closed from the short answer the charts use anyway. */
  private static final Duration SHORT_GAP = Duration.ofDays(20);

  private final IndexCandles feed;
  private final CandleArchive archive;
  private final Clock clock;
  private final TradingDays tradingDays;

  /**
   * @param feed candle feed
   * @param archive stored candles
   * @param indexes the exchange's holidays
   * @param clock time source
   */
  public CandleHistory(
      IndexCandles feed, CandleArchive archive, IndexSettings indexes, Clock clock) {
    this.feed = feed;
    this.archive = archive;
    this.clock = clock;
    this.tradingDays = new TradingDays(indexes.holidays());
  }

  /**
   * Every candle that has closed.
   *
   * @param feedSymbol symbol of the feed
   * @param interval length of a candle
   * @return oldest first
   * @throws RuntimeException when nothing is stored and the feed cannot be read
   */
  public List<Candle> all(String feedSymbol, CandleInterval interval) {
    Instant now = clock.instant();
    List<Candle> stored = archive.load(feedSymbol, interval);
    boolean shortGap = !stored.isEmpty() && stored.getLast().start().isAfter(now.minus(SHORT_GAP));
    List<Candle> fresh;
    try {
      fresh = shortGap ? feed.candles(feedSymbol, interval) : feed.longest(feedSymbol, interval);
    } catch (RuntimeException e) {
      if (stored.isEmpty()) {
        throw e;
      }
      log.warn("{} {} history not brought up to date: {}", feedSymbol, interval, e.getMessage());
      return stored;
    }
    TreeMap<Instant, Candle> all = new TreeMap<>();
    fresh.stream().filter(c -> closed(c, interval, now)).forEach(c -> all.put(c.start(), c));
    LocalDate lastOver = tradingDays.lastOver(now);
    Instant known = stored.isEmpty() ? Instant.EPOCH : stored.getLast().start();
    List<Candle> added =
        all.values().stream()
            .filter(c -> c.start().isAfter(known))
            .filter(c -> !IndexMarketData.dayOf(c).isAfter(lastOver))
            .toList();
    if (!added.isEmpty()) {
      archive.keep(feedSymbol, interval, added);
    }
    // Stored prices win: a result must not change because the feed changed its mind later.
    stored.forEach(c -> all.put(c.start(), c));
    return List.copyOf(all.values());
  }

  /** Whether a candle is complete. */
  private boolean closed(Candle c, CandleInterval interval, Instant now) {
    return interval == CandleInterval.D1
        ? tradingDays.isOver(IndexMarketData.dayOf(c), now)
        : !now.isBefore(c.start().plus(interval.length()));
  }
}
