package ai.tradepilot.signal.scorecard;

import java.time.Instant;
import java.util.List;

/**
 * The prediction scorecard over a period.
 *
 * @param since start of the period
 * @param lines totals: all instruments first, then one line per instrument
 * @param predictions every call in the period, newest first
 * @param truncated {@code true} when the period held more calls than one scorecard reads, so the
 *     oldest are missing and the totals are partial (R09: never silent)
 * @param assumptionsVersion version of the paper simulation rules the results follow
 * @param assumptions those rules in plain words
 */
public record Scorecard(
    Instant since,
    List<ScoreLine> lines,
    List<Prediction> predictions,
    boolean truncated,
    String assumptionsVersion,
    List<String> assumptions) {

  /** Copies the lists. */
  public Scorecard {
    lines = List.copyOf(lines);
    predictions = List.copyOf(predictions);
    assumptions = List.copyOf(assumptions);
  }

  /**
   * A complete scorecard under the current paper rules.
   *
   * @param since start of the period
   * @param lines totals
   * @param predictions every call, newest first
   */
  public Scorecard(Instant since, List<ScoreLine> lines, List<Prediction> predictions) {
    this(since, lines, predictions, false, PaperAssumptions.VERSION, PaperAssumptions.RULES);
  }
}
