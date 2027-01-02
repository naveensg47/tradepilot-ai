package ai.tradepilot.backtest.pastday;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Keeps one trade per market at a time, as the autopilot does (ADR-0200): of trades wanted by
 * several strategies the first one wins, and of two at the same moment the longer type.
 */
final class OneAtATime {

  private static final List<String> LONGEST_FIRST = List.of("SWING", "INTRADAY", "SCALP");

  private OneAtATime() {}

  /**
   * Picks the trades that could be taken.
   *
   * @param wanted every trade the strategies wanted
   * @param notes notes for the result
   * @return the taken ones, and the others as missed
   */
  static DayResult pick(List<DayTrade> wanted, List<String> notes) {
    List<DayTrade> taken = new ArrayList<>();
    List<DayResult.Missed> missed = new ArrayList<>();
    List<DayTrade> sorted =
        wanted.stream()
            .sorted(
                Comparator.comparing(DayTrade::openedAt)
                    .thenComparing(t -> LONGEST_FIRST.indexOf(t.type())))
            .toList();
    for (DayTrade t : sorted) {
      if (taken.isEmpty() || ended(taken.getLast(), t.openedAt())) {
        taken.add(t);
      } else {
        missed.add(
            new DayResult.Missed(
                t.openedAt(),
                t.strategy() + ", " + Words.trade(t.type(), t.side()).toLowerCase(),
                "Another trade was running on this market."));
      }
    }
    return new DayResult(taken, missed, notes);
  }

  /** Whether a trade was over at a moment. */
  static boolean ended(DayTrade trade, Instant at) {
    return trade.closedAt() != null && !trade.closedAt().isAfter(at);
  }
}
