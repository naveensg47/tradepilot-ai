package ai.tradepilot.common.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * One OHLCV candle. Prices and volume are {@link BigDecimal}, never floating point.
 *
 * <p><b>Table {@code candle}</b> (Flyway V1, mapped by {@code JdbcCandleRepository}). Why it
 * exists: the analysis engine needs candle history for indicators and backtests without
 * re-downloading it from the exchange, and the candle-close watcher compares against the latest
 * stored candle to detect that a new one has closed.
 *
 * @param symbol instrument symbol, for example {@code BTCUSD}
 * @param timeframe candle resolution
 * @param openTime epoch-aligned open time in UTC
 * @param open opening price
 * @param high highest traded price
 * @param low lowest traded price
 * @param close closing price
 * @param volume traded volume in contracts
 */
public record Candle(
    String symbol,
    Timeframe timeframe,
    Instant openTime,
    BigDecimal open,
    BigDecimal high,
    BigDecimal low,
    BigDecimal close,
    BigDecimal volume) {

  /** Validates that all fields are present and the OHLC values are internally consistent. */
  public Candle {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(timeframe, "timeframe");
    Objects.requireNonNull(openTime, "openTime");
    Objects.requireNonNull(open, "open");
    Objects.requireNonNull(high, "high");
    Objects.requireNonNull(low, "low");
    Objects.requireNonNull(close, "close");
    Objects.requireNonNull(volume, "volume");
    if (high.compareTo(low) < 0) {
      throw new IllegalArgumentException(
          "Candle high %s is below low %s for %s at %s".formatted(high, low, symbol, openTime));
    }
  }

  /** Returns the time at which this candle closes (exclusive). */
  public Instant closeTime() {
    return openTime.plus(timeframe.duration());
  }
}
