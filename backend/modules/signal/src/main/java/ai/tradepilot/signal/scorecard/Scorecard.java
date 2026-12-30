package ai.tradepilot.signal.scorecard;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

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
 * @param repeats calls left out because they repeat another one ({@link #countingRepeatsOnce}); 0
 *     while every call is counted
 */
public record Scorecard(
    Instant since,
    List<ScoreLine> lines,
    List<Prediction> predictions,
    boolean truncated,
    String assumptionsVersion,
    List<String> assumptions,
    int repeats) {

  /** Reads of one moment finish within seconds of each other; the next candle is minutes away. */
  private static final Duration SAME_MOMENT = Duration.ofMinutes(1);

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
    this(since, lines, predictions, false, PaperAssumptions.VERSION, PaperAssumptions.RULES, 0);
  }

  /**
   * The same scorecard with an idea that was read twice counted once. Two candle sizes can close at
   * the same moment, and the AI then often gives the same trade twice; two wins or two losses for
   * one idea make the share right look surer than it is. The first call made stays, whatever the
   * results were, so the choice cannot flatter the score.
   *
   * <p>Only for showing: the AI's own feedback, the nightly review and the what-if report keep
   * reading every call (ADR-0036 amendment 1).
   *
   * @return totals and calls without the repeats
   */
  public Scorecard countingRepeatsOnce() {
    List<Prediction> kept = new ArrayList<>();
    predictions.stream()
        .sorted(Comparator.comparing(Prediction::madeAt).thenComparingLong(Prediction::decisionId))
        .filter(call -> kept.stream().noneMatch(first -> sameIdea(first, call)))
        .forEach(kept::add);
    // The list keeps its own order, newest first.
    Set<Long> ids = kept.stream().map(Prediction::decisionId).collect(Collectors.toSet());
    List<Prediction> shown =
        predictions.stream().filter(p -> ids.contains(p.decisionId())).toList();
    List<ScoreLine> totals =
        lines.stream()
            .map(line ->
                ScoreLine.of(
                    line.symbol(),
                    ScorecardService.ALL.equals(line.symbol())
                        ? shown
                        : shown.stream().filter(p -> p.symbol().equals(line.symbol())).toList()))
            .toList();
    return new Scorecard(
        since,
        totals,
        shown,
        truncated,
        assumptionsVersion,
        assumptions,
        predictions.size() - shown.size());
  }

  /** Same market, side and entry price, made within {@link #SAME_MOMENT} of each other. */
  private static boolean sameIdea(Prediction first, Prediction later) {
    return first.symbol().equals(later.symbol())
        && first.direction().equals(later.direction())
        && first.entry().compareTo(later.entry()) == 0
        && Duration.between(first.madeAt(), later.madeAt()).compareTo(SAME_MOMENT) <= 0;
  }
}
