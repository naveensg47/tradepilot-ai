package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Timeframe;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Market data settings, bound from {@code tradepilot.marketdata.*}.
 *
 * @param enabled switches candle ingestion on or off
 * @param symbols instruments whose candles are stored and analysed, for example {@code BTCUSD}
 * @param timeframes candle sizes kept stored and announced on close, for example {@code 15m, 1h,
 *     4h}; each instrument's signals use one of them (ADR-0025)
 * @param backfillDays history kept available: loaded on first start, and topped up at startup when
 *     the stored history is shorter (the regime classifier needs about 90 days)
 * @param pollInterval how often to check whether a new candle has closed
 * @param staleAfterIntervals warn when no new candle arrived for this many intervals
 * @param lateCloseAfter a close announced more than this after the candle closed is marked late
 *     (after a restart, an outage or a slow exchange): recipients keep the data but start no new
 *     read or trade from it, because its prices are old (R08, ADR-0081)
 */
@ConfigurationProperties("tradepilot.marketdata")
public record MarketDataProperties(
    @DefaultValue("true") boolean enabled,
    @DefaultValue({"BTCUSD", "XAUTUSD"}) List<String> symbols,
    @DefaultValue({"15m", "1h", "4h"}) List<String> timeframes,
    @DefaultValue("90") int backfillDays,
    @DefaultValue("15s") Duration pollInterval,
    @DefaultValue("2") int staleAfterIntervals,
    @DefaultValue("90s") Duration lateCloseAfter) {

  /** Default for {@link #lateCloseAfter()}. */
  public static final Duration DEFAULT_LATE_CLOSE_AFTER = Duration.ofSeconds(90);

  /** Normalises symbols to upper case and validates the configuration at startup. */
  @ConstructorBinding
  public MarketDataProperties {
    if (symbols == null || symbols.isEmpty()) {
      throw new IllegalArgumentException("tradepilot.marketdata.symbols must not be empty");
    }
    symbols = symbols.stream().map(s -> s.trim().toUpperCase(Locale.ROOT)).distinct().toList();
    if (timeframes == null || timeframes.isEmpty()) {
      throw new IllegalArgumentException("tradepilot.marketdata.timeframes must not be empty");
    }
    timeframes = timeframes.stream().map(String::trim).distinct().toList();
    timeframes.forEach(Timeframe::fromCode);
    if (backfillDays < 1) {
      throw new IllegalArgumentException("backfillDays must be >= 1");
    }
    if (lateCloseAfter == null || lateCloseAfter.isNegative() || lateCloseAfter.isZero()) {
      throw new IllegalArgumentException("tradepilot.marketdata.late-close-after must be > 0");
    }
  }

  /**
   * Settings with the default late-close limit (90 seconds), for tests and callers written before
   * it existed.
   *
   * @param enabled switches candle ingestion on or off
   * @param symbols instruments
   * @param timeframes candle sizes
   * @param backfillDays history kept available
   * @param pollInterval how often to check
   * @param staleAfterIntervals warn after this many intervals without a candle
   */
  public MarketDataProperties(
      boolean enabled,
      List<String> symbols,
      List<String> timeframes,
      int backfillDays,
      Duration pollInterval,
      int staleAfterIntervals) {
    this(
        enabled,
        symbols,
        timeframes,
        backfillDays,
        pollInterval,
        staleAfterIntervals,
        DEFAULT_LATE_CLOSE_AFTER);
  }

  /** Returns the configured timeframes as enums, shortest first. */
  public List<Timeframe> resolvedTimeframes() {
    return timeframes.stream().map(Timeframe::fromCode).sorted().toList();
  }

  /**
   * Tells whether candles of this size are stored (and so read from the database).
   *
   * @param timeframe a candle size
   * @return {@code true} if it is one of the configured timeframes
   */
  public boolean stores(Timeframe timeframe) {
    return resolvedTimeframes().contains(timeframe);
  }
}
