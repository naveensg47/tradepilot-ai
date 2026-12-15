package ai.tradepilot.backtest.research.health;

import ai.tradepilot.backtest.research.engine.SliceStats;

/**
 * Decides how an adopted strategy is doing from its fresh replay (ADR-0067). Pure, so it is easy to
 * test and to explain.
 *
 * <ul>
 *   <li><b>Quiet</b>: fewer than {@code minTrades} trades in the last 90 days; too few to judge.
 *   <li><b>Broken</b>: losing over the last 90 days, and either fallen deeper than the search said
 *       was likely at worst, or losing more than a quarter of the risk per trade on average.
 *   <li><b>Weakening</b>: flat or losing over the last 90 days, or the last 30 days losing while
 *       the 90 days made less than half of what the search promised.
 *   <li><b>Healthy</b>: otherwise.
 * </ul>
 */
public final class HealthJudge {

  /** Average loss per trade that counts as clearly broken, in R. */
  static final double BROKEN_AVG_R = -0.25;

  private HealthJudge() {}

  /**
   * A status with its reason.
   *
   * @param status how it is doing
   * @param reason one plain sentence with the numbers
   */
  public record Judgement(HealthStatus status, String reason) {}

  /**
   * Judges a strategy.
   *
   * @param last30 results of the last 30 days
   * @param last90 results of the last 90 days
   * @param expectedAvgR what its search measured on unseen months, or {@code null}
   * @param expectedWorstDrawdownR the drawdown its search said was likely at worst, or {@code null}
   * @param minTrades fewest trades to judge
   * @return status and reason
   */
  public static Judgement judge(
      SliceStats last30,
      SliceStats last90,
      Double expectedAvgR,
      Double expectedWorstDrawdownR,
      int minTrades) {
    String numbers =
        "%d trades in 90 days, %+.2fR a trade after costs (%d in 30 days, %+.2fR)"
            .formatted(last90.trades(), last90.avgR(), last30.trades(), last30.avgR());
    String promise =
        expectedAvgR == null ? "" : "; its search promised %+.2fR".formatted(expectedAvgR);
    if (last90.trades() < minTrades) {
      return new Judgement(
          HealthStatus.QUIET, "Too few signals to judge: " + numbers + promise + ".");
    }
    boolean deeperThanLikely =
        expectedWorstDrawdownR != null
            && expectedWorstDrawdownR > 0
            && last90.maxDrawdownR() > expectedWorstDrawdownR;
    if (last90.avgR() < 0 && (deeperThanLikely || last90.avgR() <= BROKEN_AVG_R)) {
      String why =
          deeperThanLikely
              ? "fell %.1fR from its peak, deeper than the %.1fR its search said was likely"
                  .formatted(last90.maxDrawdownR(), expectedWorstDrawdownR)
              : "loses clearly";
      return new Judgement(
          HealthStatus.BROKEN, "Stopped working: " + why + ". " + numbers + promise + ".");
    }
    boolean fadingNow =
        last30.trades() >= 3
            && last30.avgR() < 0
            && expectedAvgR != null
            && last90.avgR() < expectedAvgR / 2;
    if (last90.avgR() <= 0 || fadingNow) {
      return new Judgement(HealthStatus.WEAKENING, "Weakening: " + numbers + promise + ".");
    }
    return new Judgement(HealthStatus.HEALTHY, "Working: " + numbers + promise + ".");
  }
}
