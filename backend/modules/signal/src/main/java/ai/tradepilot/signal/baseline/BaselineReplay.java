package ai.tradepilot.signal.baseline;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.util.List;

/**
 * Replays the price action reader's own setup after the close (R16). Pure, no I/O.
 *
 * <p>Assumptions, stated with the report: entry at the close price, the reader's stop, its target
 * or {@link #DEFAULT_REWARD_R} times the risk when it gave none, no fees, a candle that touches
 * both stop and target counts the stop (as in ADR-0019), and a setup still open after the holding
 * time is scored at the last close.
 */
public final class BaselineReplay {

  /** Reward used when the reader saw a clear path (target 0), in R. */
  public static final double DEFAULT_REWARD_R = 2.0;

  private BaselineReplay() {}

  /**
   * One scored setup.
   *
   * @param outcome how it ended
   * @param r result in R (risk units); 0 for no data and invalid
   */
  public record Result(BaselineOutcome outcome, double r) {}

  /**
   * Replays one setup.
   *
   * @param direction long or short
   * @param entry entry price (the close)
   * @param stop the reader's stop
   * @param target the reader's target, or 0 for a clear path
   * @param after candles opening at or after the close, oldest first, already cut to the holding
   *     time
   * @return the result
   */
  public static Result replay(
      Direction direction, double entry, double stop, double target, List<Candle> after) {
    int sign = direction.sign();
    double risk = (entry - stop) * sign;
    if (!(risk > 0)) {
      return new Result(BaselineOutcome.INVALID, 0);
    }
    double goal = target > 0 ? target : entry + sign * DEFAULT_REWARD_R * risk;
    if (!((goal - entry) * sign > 0)) {
      return new Result(BaselineOutcome.INVALID, 0);
    }
    if (after.isEmpty()) {
      return new Result(BaselineOutcome.NO_DATA, 0);
    }
    double lastClose = entry;
    for (Candle c : after) {
      double high = c.high().doubleValue();
      double low = c.low().doubleValue();
      boolean stopHit = sign > 0 ? low <= stop : high >= stop;
      boolean goalHit = sign > 0 ? high >= goal : low <= goal;
      if (stopHit) {
        return new Result(BaselineOutcome.LOSS, -1);
      }
      if (goalHit) {
        return new Result(BaselineOutcome.WIN, (goal - entry) * sign / risk);
      }
      lastClose = c.close().doubleValue();
    }
    return new Result(BaselineOutcome.TIMED_OUT, (lastClose - entry) * sign / risk);
  }
}
