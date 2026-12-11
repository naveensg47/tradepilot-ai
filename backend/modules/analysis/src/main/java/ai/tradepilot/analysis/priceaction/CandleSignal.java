package ai.tradepilot.analysis.priceaction;

/** The shape of the last closed candle, read with the one before it. */
public enum CandleSignal {
  /** A green candle whose body swallows the previous red body: buyers took over. */
  BULLISH_ENGULFING("bullish engulfing: buyers swallowed the last red candle", true, false),
  /** A red candle whose body swallows the previous green body: sellers took over. */
  BEARISH_ENGULFING("bearish engulfing: sellers swallowed the last green candle", false, true),
  /** A long lower wick and a close near the top: lower prices were rejected. */
  BULLISH_REJECTION("long lower wick: lower prices were rejected", true, false),
  /** A long upper wick and a close near the bottom: higher prices were rejected. */
  BEARISH_REJECTION("long upper wick: higher prices were rejected", false, true),
  /** A big green body closing near its high: strong buying. */
  BULLISH_MOMENTUM("big green candle closing near its high: strong buying", true, false),
  /** A big red body closing near its low: strong selling. */
  BEARISH_MOMENTUM("big red candle closing near its low: strong selling", false, true),
  /** Inside the previous candle's range: the market is pausing. */
  INSIDE_BAR("inside the previous candle: a pause", false, false),
  /** Nothing special. */
  NONE("an ordinary candle", false, false);

  private final String plain;
  private final boolean bullish;
  private final boolean bearish;

  /**
   * @param plain the trader's words
   * @param bullish favours buyers
   * @param bearish favours sellers
   */
  CandleSignal(String plain, boolean bullish, boolean bearish) {
    this.plain = plain;
    this.bullish = bullish;
    this.bearish = bearish;
  }

  /** Returns the shape in the trader's words. */
  public String plain() {
    return plain;
  }

  /** {@code true} when the shape favours buyers. */
  public boolean bullish() {
    return bullish;
  }

  /** {@code true} when the shape favours sellers. */
  public boolean bearish() {
    return bearish;
  }
}
