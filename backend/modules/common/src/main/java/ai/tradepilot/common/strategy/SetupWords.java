package ai.tradepilot.common.strategy;

import java.util.Map;

/** When the shared kinds of entry trade, in plain words, the same for every account (ADR-0201). */
public final class SetupWords {

  /** Every rule is the same for both directions. */
  public static final String MIRRORED = " The opposite for a fall.";

  private SetupWords() {}

  /**
   * Describes a kind of entry with its values.
   *
   * @param family kind of entry
   * @param p its values, as {@code SetupRules} reads them
   * @return one or two sentences
   */
  public static String of(SetupFamily family, Map<String, Integer> p) {
    return switch (family) {
      case TREND_PULLBACK ->
          "In a rising trend (average of %d candles above that of %d) the price dips to the faster average and closes back above it."
                  .formatted(p.get("fast"), p.get("slow"))
              + MIRRORED;
      case BREAKOUT ->
          "First close above the highest price of the last %d candles, above the average of %d."
                  .formatted(p.get("lookback"), p.get("trend"))
              + MIRRORED;
      case EMA_CROSS ->
          "The average of %d candles crosses above that of %d."
                  .formatted(p.get("fast"), p.get("slow"))
              + MIRRORED;
      case MEAN_REVERSION ->
          "After a sharp fall the price recovers: RSI comes back above %d."
                  .formatted(p.get("level"))
              + MIRRORED;
      case SWEEP_RECLAIM ->
          "The price drops below the lowest price of the last %d candles and closes back above it."
                  .formatted(p.get("lookback"))
              + MIRRORED;
      case TREND_DIP ->
          "Above the average of %d candles, a short dip ends: RSI comes back above %d."
                  .formatted(p.get("trend"), p.get("level"))
              + MIRRORED;
    };
  }
}
