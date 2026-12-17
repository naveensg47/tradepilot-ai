package ai.tradepilot.signal.radar;

import ai.tradepilot.analysis.priceaction.PriceActionReader;
import java.util.List;

/**
 * What the radar saw on one candle size.
 *
 * @param timeframe candle size code, for example {@code 3m}
 * @param bars closed bars the reader got
 * @param structure the market structure in plain words, or empty when there were too few bars
 * @param readable whether there were enough bars to read ({@link PriceActionReader#MIN_CANDLES})
 * @param missing plain notes on context that is missing on this size, empty when complete
 */
public record RadarFrame(
    String timeframe, int bars, String structure, boolean readable, List<String> missing) {

  /** Copies the list. */
  public RadarFrame {
    missing = List.copyOf(missing);
  }
}
