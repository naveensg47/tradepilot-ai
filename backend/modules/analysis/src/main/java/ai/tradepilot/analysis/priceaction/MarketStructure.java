package ai.tradepilot.analysis.priceaction;

import java.util.Locale;

/**
 * The market structure at a candle close.
 *
 * @param trend rising, falling or sideways
 * @param lastBreak what the last candle did to the structure
 * @param lastSwingHigh the latest confirmed swing high, or 0 when none
 * @param lastSwingLow the latest confirmed swing low, or 0 when none
 */
public record MarketStructure(
    Structure trend, StructureBreak lastBreak, double lastSwingHigh, double lastSwingLow) {

  /** No structure known (too few candles). */
  public static MarketStructure unknown() {
    return new MarketStructure(Structure.SIDEWAYS, StructureBreak.NONE, 0, 0);
  }

  /**
   * One line for the AI and the logs.
   *
   * @return for example "rising (higher highs and higher lows); last swing high 4210.5, low 4190"
   */
  public String plain() {
    return String.format(
        Locale.ROOT,
        "%s; last swing high %s, last swing low %s; last candle: %s",
        trend.plain(),
        lastSwingHigh == 0 ? "n/a" : PriceText.of(lastSwingHigh),
        lastSwingLow == 0 ? "n/a" : PriceText.of(lastSwingLow),
        lastBreak.plain());
  }
}
