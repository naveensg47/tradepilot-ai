package ai.tradepilot.analysis.priceaction;

/** Where a key level comes from. Orders (stops, limits) cluster at all of them. */
public enum LevelKind {
  /** Yesterday's high (UTC day). */
  PREVIOUS_DAY_HIGH("yesterday's high", true),
  /** Yesterday's low (UTC day). */
  PREVIOUS_DAY_LOW("yesterday's low", true),
  /** Today's high so far. */
  TODAY_HIGH("today's high", true),
  /** Today's low so far. */
  TODAY_LOW("today's low", true),
  /** A major swing high on the chart. */
  SWING_HIGH("swing high", true),
  /** A major swing low on the chart. */
  SWING_LOW("swing low", true),
  /** A round number. Shown for context only; not used for stops, sweeps or targets. */
  ROUND_NUMBER("round number", false);

  private final String plain;
  private final boolean strong;

  /**
   * @param plain the trader's words
   * @param strong {@code true} when setups and targets may use it
   */
  LevelKind(String plain, boolean strong) {
    this.plain = plain;
    this.strong = strong;
  }

  /** Returns the kind in the trader's words. */
  public String plain() {
    return plain;
  }

  /** {@code true} when setups and targets may use it. */
  public boolean strong() {
    return strong;
  }

  /** {@code true} for highs, where sell stops of shorts and breakout buyers wait. */
  public boolean high() {
    return this == PREVIOUS_DAY_HIGH || this == TODAY_HIGH || this == SWING_HIGH;
  }
}
