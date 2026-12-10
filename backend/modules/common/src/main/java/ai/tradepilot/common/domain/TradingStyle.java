package ai.tradepilot.common.domain;

/**
 * How the trader wants to trade an instrument (ADR-0029). Each style is a preset of the signal
 * rules, described by the signal module's StyleProfile.
 */
public enum TradingStyle {
  /** Quick trades on 5-minute candles with fixed point targets (BTC 200, gold 10). */
  SCALP,
  /** Trades held for a few hours on 15-minute candles, targets in multiples of the risk. */
  INTRADAY,
  /** Calmer trades held up to a day or two on 1-hour candles, targets in multiples of the risk. */
  SWING;

  /**
   * Parses a style name, ignoring case.
   *
   * @param name for example {@code scalp}
   * @return the style
   * @throws IllegalArgumentException for an unknown name
   */
  public static TradingStyle parse(String name) {
    try {
      return valueOf(String.valueOf(name).trim().toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          "Unknown style: " + name + " (use SCALP, INTRADAY or SWING)");
    }
  }
}
