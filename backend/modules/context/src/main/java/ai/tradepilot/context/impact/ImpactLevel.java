package ai.tradepilot.context.impact;

/** How much a kind of news moved a market in the past, against an ordinary day at the same hour. */
public enum ImpactLevel {
  /** The whole first hour was far wider than usual. */
  BIG,
  /** A jump in the first minutes that mostly faded into an ordinary hour. */
  SOME,
  /** No clear difference from an ordinary day. */
  LITTLE;

  /** From this many times the ordinary first hour a release counts as {@link #BIG}. */
  static final double BIG_HOUR = 1.8;

  /** From this many times the ordinary first 15 minutes a release counts as {@link #SOME}. */
  static final double SOME_START = 1.4;

  /**
   * The level for how many times larger than usual the moves were.
   *
   * @param first15 typical first 15 minutes divided by an ordinary 15 minutes
   * @param hour typical first hour divided by an ordinary hour
   * @return the level
   */
  static ImpactLevel of(double first15, double hour) {
    if (hour >= BIG_HOUR) {
      return BIG;
    }
    return first15 >= SOME_START ? SOME : LITTLE;
  }
}
