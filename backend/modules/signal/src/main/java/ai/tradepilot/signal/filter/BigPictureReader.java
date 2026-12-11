package ai.tradepilot.signal.filter;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads the bigger trend from stored candles (ADR-0033). For each bigger candle size it takes the
 * closed candles up to the moment and compares the close with a fast and a slow moving average:
 *
 * <ul>
 *   <li>up: close above the slow average and the fast average above the slow one;
 *   <li>down: the mirror image;
 *   <li>mixed: anything else, or too few candles.
 * </ul>
 *
 * <p>Deliberately simple and visible on any chart (EMA 20 and 50 are the chart's default lines), so
 * the trader can check the badge with their own eyes.
 */
@Component
public class BigPictureReader {

  private static final Logger log = LoggerFactory.getLogger(BigPictureReader.class);

  private final CandleRepository candles;
  private final BigPictureSettings settings;

  /**
   * @param candles stored candles
   * @param settings sizes and averages
   */
  public BigPictureReader(CandleRepository candles, BigPictureSettings settings) {
    this.candles = candles;
    this.settings = settings;
  }

  /**
   * Reads the big picture at a moment, from candles that had closed by then.
   *
   * @param symbol instrument symbol
   * @param at the moment, for example the close of the analysed candle
   * @return the big picture; mixed when a size has too few candles
   */
  public BigPicture read(String symbol, Instant at) {
    List<FrameTrend> frames = new ArrayList<>();
    for (Timeframe size : settings.sizes()) {
      // Candles that opened before the current one of this size began have all closed by now.
      List<Candle> closed = candles.findLatest(symbol, size, size.floor(at), settings.candles());
      frames.add(trendOf(size, closed, settings.fastEma(), settings.slowEma()));
    }
    BigPicture picture = BigPicture.of(frames);
    log.debug("{} big picture {} ({})", symbol, picture.overall(), picture.plain());
    return picture;
  }

  /**
   * The trend of one candle size. Pure, so it is tested without a database.
   *
   * @param size the candle size
   * @param closed closed candles, oldest first
   * @param fast fast average period
   * @param slow slow average period
   * @return the reading; mixed with zeros when fewer than {@code 2 x slow} candles
   */
  static FrameTrend trendOf(Timeframe size, List<Candle> closed, int fast, int slow) {
    if (closed.size() < slow * 2) {
      log.warn(
          "Big picture: only {} {} candles stored, {} needed; counting it as mixed",
          closed.size(),
          size.code(),
          slow * 2);
      return new FrameTrend(size.code(), Trend.MIXED, 0, 0, 0, closed.size());
    }
    double close = closed.getLast().close().doubleValue();
    double fastEma = ema(closed, fast);
    double slowEma = ema(closed, slow);
    Trend trend;
    if (close > slowEma && fastEma > slowEma) {
      trend = Trend.UP;
    } else if (close < slowEma && fastEma < slowEma) {
      trend = Trend.DOWN;
    } else {
      trend = Trend.MIXED;
    }
    return new FrameTrend(size.code(), trend, close, fastEma, slowEma, closed.size());
  }

  /** Exponential moving average of the closes, seeded with the simple average of the first ones. */
  static double ema(List<Candle> closed, int period) {
    double sum = 0;
    for (int i = 0; i < period; i++) {
      sum += closed.get(i).close().doubleValue();
    }
    double value = sum / period;
    double k = 2.0 / (period + 1);
    for (int i = period; i < closed.size(); i++) {
      value += k * (closed.get(i).close().doubleValue() - value);
    }
    return value;
  }
}
