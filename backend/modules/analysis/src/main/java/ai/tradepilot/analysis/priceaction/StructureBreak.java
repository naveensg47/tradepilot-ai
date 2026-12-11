package ai.tradepilot.analysis.priceaction;

/**
 * What the last closed candle did to the structure. A break in the direction of the structure
 * continues it (traders call it a break of structure); a break against it is the first sign of a
 * turn (a change of character).
 */
public enum StructureBreak {
  /** No swing point closed through. */
  NONE("no break"),
  /** Closed above the last swing high in a rising or sideways market. */
  BREAK_UP("closed above the last swing high (break of structure up)"),
  /** Closed below the last swing low in a falling or sideways market. */
  BREAK_DOWN("closed below the last swing low (break of structure down)"),
  /** Closed above the last swing high while the structure was falling: a possible turn up. */
  TURN_UP("closed above the last lower high: falling structure may be turning up"),
  /** Closed below the last swing low while the structure was rising: a possible turn down. */
  TURN_DOWN("closed below the last higher low: rising structure may be turning down");

  private final String plain;

  /**
   * @param plain the trader's words
   */
  StructureBreak(String plain) {
    this.plain = plain;
  }

  /** Returns the break in the trader's words. */
  public String plain() {
    return plain;
  }

  /** {@code true} for a break or turn upwards. */
  public boolean up() {
    return this == BREAK_UP || this == TURN_UP;
  }

  /** {@code true} for a break or turn downwards. */
  public boolean down() {
    return this == BREAK_DOWN || this == TURN_DOWN;
  }
}
