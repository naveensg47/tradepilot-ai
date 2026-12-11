package ai.tradepilot.signal.priceaction;

import ai.tradepilot.common.domain.Timeframe;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Price action settings, bound from {@code tradepilot.signal.price-action.*} (ADR-0035).
 *
 * @param enabled {@code false} goes back to the indicator setups only (ADR-0029)
 * @param candles candles of the style's size the reader gets (enough for yesterday's high and low:
 *     about two days of 5 minute candles)
 * @param higherTimeframe bigger candle size whose structure is shown as context
 * @param higherCandles candles of the bigger size to read
 * @param tradeChoppyMarkets {@code true} lets a price action setup trade when the regime is chaotic
 *     (big fast moves are where sweeps and momentum breaks happen); the stop rules still apply
 */
@ConfigurationProperties("tradepilot.signal.price-action")
public record PriceActionSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("600") int candles,
    @DefaultValue("1h") String higherTimeframe,
    @DefaultValue("200") int higherCandles,
    @DefaultValue("true") boolean tradeChoppyMarkets) {

  /** Validates the settings at startup. */
  public PriceActionSettings {
    if (candles < 40 || higherCandles < 40) {
      throw new IllegalArgumentException("price-action needs at least 40 candles per size");
    }
    Timeframe.fromCode(higherTimeframe);
  }

  /** The defaults: on, 600 candles, 1 hour context, choppy markets allowed. */
  public static PriceActionSettings defaults() {
    return new PriceActionSettings(true, 600, "1h", 200, true);
  }

  /** Price action off: the pipeline behaves as before ADR-0035. */
  public static PriceActionSettings off() {
    return new PriceActionSettings(false, 600, "1h", 200, false);
  }

  /** The bigger size as a timeframe. */
  public Timeframe higher() {
    return Timeframe.fromCode(higherTimeframe);
  }
}
