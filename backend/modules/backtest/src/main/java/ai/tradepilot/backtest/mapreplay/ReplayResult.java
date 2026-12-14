package ai.tradepilot.backtest.mapreplay;

import java.time.Instant;

/**
 * One idea's replay in one window.
 *
 * @param ideaId ready trade id
 * @param symbol instrument
 * @param setupType kind of setup
 * @param conviction 1 to 5
 * @param liveEnd how it ended live
 * @param window which window
 * @param outcome what happened, judged by the plan exit
 * @param entry entry price, or {@code null} when not entered
 * @param entryAt entry time, or {@code null}
 * @param exitAt exit time of the plan rule, or {@code null}
 * @param tp1R result in R closing everything at TP1, after costs, or {@code null}
 * @param planR result in R with half at TP1, stop to entry, the rest at TP2, after costs, or {@code
 *     null}
 * @param tp1Points the TP1 rule's result in points after costs, or {@code null}
 * @param planPoints the plan rule's result in points after costs, or {@code null}
 */
public record ReplayResult(
    long ideaId,
    String symbol,
    String setupType,
    int conviction,
    String liveEnd,
    ReplayWindow window,
    ReplayOutcome outcome,
    Double entry,
    Instant entryAt,
    Instant exitAt,
    Double tp1R,
    Double planR,
    Double tp1Points,
    Double planPoints) {

  /** {@code true} when the idea entered and closed, so it counts in the results. */
  public boolean traded() {
    return outcome == ReplayOutcome.WIN || outcome == ReplayOutcome.LOSS;
  }
}
