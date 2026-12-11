package ai.tradepilot.analysis.priceaction;

/** Direction of the market structure read from the last two swing highs and swing lows. */
public enum Structure {
  /** Higher highs and higher lows. */
  UP("rising (higher highs and higher lows)"),
  /** Lower highs and lower lows. */
  DOWN("falling (lower highs and lower lows)"),
  /** Anything else: no clear staircase. */
  SIDEWAYS("sideways (no clear staircase)");

  private final String plain;

  /**
   * @param plain the trader's words
   */
  Structure(String plain) {
    this.plain = plain;
  }

  /** Returns the structure in the trader's words. */
  public String plain() {
    return plain;
  }
}
