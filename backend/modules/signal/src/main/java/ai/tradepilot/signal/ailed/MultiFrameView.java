package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The bigger charts around the entry chart (ADR-0039): for each of {@link
 * AiLedSettings#contextTimeframes()} (4h, 1h and 15m by default) the price action read of the
 * candles closed by now, so the AI reads top down: direction and big levels, then the setup, then
 * the 5 minute entry.
 */
@Component
public class MultiFrameView {

  private static final Logger log = LoggerFactory.getLogger(MultiFrameView.class);

  /** Candles read per size: enough for structure, yesterday's levels on 15m and swings on 4h. */
  static final int CANDLES = 200;

  /** Fewer candles than this give no useful read. */
  static final int MIN_CANDLES = 40;

  /** Newest candles of each bigger chart listed as numbers for the AI (ADR-0116). */
  static final int LAST_CANDLES = 6;

  private final CandleRepository candles;
  private final PriceActionReader reader;
  private final AiLedSettings settings;

  /**
   * @param candles stored candles
   * @param reader the chart reader
   * @param settings which sizes to read
   */
  public MultiFrameView(
      CandleRepository candles, PriceActionReader reader, AiLedSettings settings) {
    this.candles = candles;
    this.reader = reader;
    this.settings = settings;
  }

  /**
   * The reads of the bigger sizes as plain lines, biggest first; a size without enough candles is
   * left out (and logged), so a read never fails because of it.
   *
   * @param symbol instrument
   * @param closeTime close time of the entry candle; only candles closed by then are read
   * @return the lines, or an empty string
   */
  public String describe(String symbol, Instant closeTime) {
    StringBuilder text = new StringBuilder(1024);
    for (Timeframe tf : settings.context()) {
      try {
        List<Candle> closed = candles.findLatest(symbol, tf, tf.floor(closeTime), CANDLES);
        if (closed.size() < MIN_CANDLES) {
          log.debug(
              "{} {}: only {} candles, left out of the read", symbol, tf.code(), closed.size());
          continue;
        }
        text.append(tf.code()).append(" chart:\n").append(reader.read(closed).describe());
        text.append(lastCandles(closed));
      } catch (RuntimeException e) {
        log.warn("{} {} chart unavailable for the AI: {}", symbol, tf.code(), e.getMessage());
      }
    }
    return text.toString();
  }

  /**
   * The newest closed candles of a bigger chart as numbers (ADR-0116), so the AI reads the 15m and
   * hourly bars themselves, not only their summary.
   *
   * @param closed closed candles, oldest first
   * @return one line starting with "- "
   */
  static String lastCandles(List<Candle> closed) {
    List<Candle> last = closed.subList(Math.max(0, closed.size() - LAST_CANDLES), closed.size());
    StringBuilder text =
        new StringBuilder("- last ")
            .append(last.size())
            .append(" candles, oldest first (O/H/L/C): ");
    for (int i = 0; i < last.size(); i++) {
      Candle c = last.get(i);
      text.append(i == 0 ? "" : "; ")
          .append(c.open().stripTrailingZeros().toPlainString())
          .append('/')
          .append(c.high().stripTrailingZeros().toPlainString())
          .append('/')
          .append(c.low().stripTrailingZeros().toPlainString())
          .append('/')
          .append(c.close().stripTrailingZeros().toPlainString());
    }
    return text.append('\n').toString();
  }
}
