package ai.tradepilot.signal.scorecard;

import java.time.Instant;
import java.util.List;

/**
 * The prediction scorecard over a period.
 *
 * @param since start of the period
 * @param lines totals: all instruments first, then one line per instrument
 * @param predictions every call in the period, newest first
 */
public record Scorecard(Instant since, List<ScoreLine> lines, List<Prediction> predictions) {

  /** Copies the lists. */
  public Scorecard {
    lines = List.copyOf(lines);
    predictions = List.copyOf(predictions);
  }
}
