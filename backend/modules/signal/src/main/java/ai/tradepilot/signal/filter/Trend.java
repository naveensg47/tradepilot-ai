package ai.tradepilot.signal.filter;

/** Which way a market is going on one candle size, or overall across sizes (ADR-0033). */
public enum Trend {
  /** Price above its slow average, fast average above the slow one. */
  UP,
  /** Price below its slow average, fast average below the slow one. */
  DOWN,
  /** No clear direction, or the candle sizes disagree. */
  MIXED;

  /**
   * The trend in plain words for the trader.
   *
   * @return "up", "down" or "mixed"
   */
  public String plain() {
    return name().toLowerCase(java.util.Locale.ROOT);
  }
}
