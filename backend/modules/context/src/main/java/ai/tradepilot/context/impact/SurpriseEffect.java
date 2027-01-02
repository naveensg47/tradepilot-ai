package ai.tradepilot.context.impact;

/**
 * What one market did after releases that came in on one side of the forecast (ADR-0210). Moves are
 * in percent of the price just before the release.
 *
 * @param symbol the market
 * @param side whether the result was above or below the forecast
 * @param releases past releases measured
 * @param up15 how many of them stood higher 15 minutes later
 * @param middle15 the middle one of their moves after 15 minutes, negative when prices fell
 * @param up60 how many stood higher an hour later
 * @param middle60 the middle one of their moves after an hour
 */
public record SurpriseEffect(
    String symbol, Side side, int releases, int up15, double middle15, int up60, double middle60) {

  /** From this share of the past releases on, a direction is called usual. */
  private static final double USUAL = 0.6;

  /** Where a result lands against its forecast. */
  public enum Side {
    /** Higher than forecast. */
    ABOVE,
    /** Lower than forecast. */
    BELOW
  }

  /** Which way a market usually went. */
  public enum Usual {
    /** At least 60 of 100 stood higher. */
    UP,
    /** At least 60 of 100 stood lower. */
    DOWN,
    /** Neither: no better than a coin flip. */
    UNCLEAR
  }

  /**
   * Which way the market usually went in the first 15 minutes.
   *
   * @return up, down or unclear
   */
  public Usual usual() {
    double up = (double) up15 / releases;
    return up >= USUAL ? Usual.UP : up <= 1 - USUAL ? Usual.DOWN : Usual.UNCLEAR;
  }
}
