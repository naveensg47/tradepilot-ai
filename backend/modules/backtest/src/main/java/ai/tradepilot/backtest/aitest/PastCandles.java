package ai.tradepilot.backtest.aitest;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One market's candles as they were known at a past moment (ADR-0137). The live read's own classes
 * read through this instead of the database, and a candle that had not closed yet is never handed
 * out, whatever they ask for. That is the guard against peeking.
 *
 * <p>A view belongs to one thread; {@link #at} makes a new one over the same candles.
 */
final class PastCandles implements CandleRepository {

  private final String symbol;
  private final Map<Timeframe, List<Candle>> candles;
  private final Instant now;

  /**
   * @param symbol the market
   * @param candles candles per size, oldest first
   * @param now nothing that closed after this moment is visible
   */
  PastCandles(String symbol, Map<Timeframe, List<Candle>> candles, Instant now) {
    this.symbol = symbol;
    this.candles = new EnumMap<>(candles);
    this.now = now;
  }

  /**
   * The same candles seen from another moment.
   *
   * @param moment the new "now"
   * @return a new view
   */
  PastCandles at(Instant moment) {
    return new PastCandles(symbol, candles, moment);
  }

  /** {@inheritDoc} */
  @Override
  public List<Candle> findLatest(String symbol, Timeframe timeframe, Instant before, int limit) {
    List<Candle> known = known(symbol, timeframe);
    int end = firstAtOrAfter(known, before);
    return List.copyOf(known.subList(Math.max(0, end - limit), end));
  }

  /** {@inheritDoc} */
  @Override
  public List<Candle> findRange(String symbol, Timeframe timeframe, Instant from, Instant to) {
    List<Candle> known = known(symbol, timeframe);
    int start = firstAtOrAfter(known, from);
    return List.copyOf(known.subList(start, Math.max(start, firstAtOrAfter(known, to))));
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Instant> findLatestOpenTime(String symbol, Timeframe timeframe) {
    List<Candle> known = known(symbol, timeframe);
    return known.isEmpty() ? Optional.empty() : Optional.of(known.getLast().openTime());
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Instant> findEarliestOpenTime(String symbol, Timeframe timeframe) {
    List<Candle> known = known(symbol, timeframe);
    return known.isEmpty() ? Optional.empty() : Optional.of(known.getFirst().openTime());
  }

  /** {@inheritDoc} */
  @Override
  public Optional<String> findSource(String symbol, Timeframe timeframe) {
    return Optional.empty();
  }

  /** Not supported: the past cannot be changed. */
  @Override
  public int upsertAll(List<Candle> candles) {
    throw new UnsupportedOperationException("Past candles are read-only");
  }

  /** Not supported: the past cannot be changed. */
  @Override
  public void saveSource(String symbol, Timeframe timeframe, String source) {
    throw new UnsupportedOperationException("Past candles are read-only");
  }

  /** The candles of a size that had closed by now. */
  private List<Candle> known(String asked, Timeframe timeframe) {
    if (!symbol.equals(asked)) {
      throw new IllegalArgumentException("No past candles of " + asked + " here");
    }
    List<Candle> all = candles.getOrDefault(timeframe, List.of());
    // A candle closed by now opened at least one candle length before it.
    Instant firstHidden = now.minus(timeframe.duration()).plusNanos(1);
    return all.subList(0, firstAtOrAfter(all, firstHidden));
  }

  /** Index of the first candle opening at or after a moment; the size when there is none. */
  private static int firstAtOrAfter(List<Candle> list, Instant moment) {
    int low = 0;
    int high = list.size();
    while (low < high) {
      int middle = (low + high) >>> 1;
      if (list.get(middle).openTime().isBefore(moment)) {
        low = middle + 1;
      } else {
        high = middle;
      }
    }
    return low;
  }
}
