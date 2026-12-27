package ai.tradepilot.backtest.research.adopt;

import java.time.Instant;

/**
 * Table strategy_trial: why? A new strategy practises before it places orders, and that has to
 * survive a restart (ADR-0148). One row per adoption that is on trial.
 *
 * @param adoptedStrategyId the adoption
 * @param startedAt when it was adopted
 * @param endsAt when it may start trading at the earliest
 * @param practice its practice trades at the newest check
 */
public record StrategyTrial(
    long adoptedStrategyId, Instant startedAt, Instant endsAt, Practice practice) {

  /**
   * What practice trades came to, after costs.
   *
   * @param open trades still running
   * @param closed finished trades
   * @param wins finished trades with a profit
   * @param totalR result of the finished trades, in R
   */
  public record Practice(int open, int closed, int wins, double totalR) {

    /** No trades yet. */
    public static final Practice NONE = new Practice(0, 0, 0, 0);

    /**
     * Adds the trades of another part of the same playbook.
     *
     * @param other its trades
     * @return both together
     */
    public Practice plus(Practice other) {
      return new Practice(
          open + other.open, closed + other.closed, wins + other.wins, totalR + other.totalR);
    }
  }

  /** How a trial ended. */
  public enum Outcome {
    /** The days are over and practice did not lose too much. */
    PASSED,
    /** The trader started the strategy before the trial was over. */
    STARTED_BY_TRADER
  }
}
