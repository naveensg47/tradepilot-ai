package ai.tradepilot.api.insights;

import ai.tradepilot.analysis.levels.LevelCall;
import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.signal.levelcalls.LevelCallResult;
import ai.tradepilot.signal.levelcalls.ScoredLevelCall;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * The AI's level calls on one instrument (ADR-0122).
 *
 * @param symbol instrument
 * @param days days counted
 * @param right decided calls that were right
 * @param decided decided calls
 * @param open calls still waiting or being tested, newest first
 * @param past settled calls that were tested, newest first (at most ten)
 */
public record LevelCallsView(
    String symbol, int days, int right, int decided, List<CallView> open, List<CallView> past) {

  private static final int PAST_SHOWN = 10;

  /**
   * One call.
   *
   * @param decisionId the read that made it
   * @param madeAt when
   * @param level the level, a decimal string
   * @param side RESISTANCE or SUPPORT
   * @param expect TURN_BACK, BREAK or FAKE_BREAK
   * @param target the price expected next
   * @param points distance from the level to the target
   * @param reason why, in one plain sentence
   * @param result WAITING, AT_LEVEL, RIGHT or WRONG
   * @param settledAt when it was decided, {@code null} while open
   */
  public record CallView(
      long decisionId,
      Instant madeAt,
      String level,
      String side,
      String expect,
      String target,
      String points,
      String reason,
      String result,
      Instant settledAt) {

    /** Converts a scored call. */
    static CallView from(ScoredLevelCall s) {
      LevelCall c = s.made().call();
      return new CallView(
          s.made().decisionId(),
          s.made().madeAt(),
          price(c.level()),
          c.fromBelow() ? "RESISTANCE" : "SUPPORT",
          c.expect().name(),
          price(c.target()),
          price(c.points()),
          c.reason(),
          s.result().name(),
          s.settledAt());
    }

    /** A price as text with at most two decimals. */
    private static String price(double value) {
      return Decimals.text(BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP));
    }
  }

  /**
   * Builds the view.
   *
   * @param symbol instrument
   * @param days days counted
   * @param scored the scored calls
   * @return the view
   */
  static LevelCallsView from(String symbol, int days, List<ScoredLevelCall> scored) {
    List<ScoredLevelCall> newest =
        scored.stream()
            .sorted(Comparator.comparing((ScoredLevelCall s) -> s.made().madeAt()).reversed())
            .toList();
    List<ScoredLevelCall> decided = newest.stream().filter(s -> s.result().decided()).toList();
    return new LevelCallsView(
        symbol,
        days,
        (int) decided.stream().filter(s -> s.result() == LevelCallResult.RIGHT).count(),
        decided.size(),
        newest.stream().filter(s -> s.result().open()).map(CallView::from).toList(),
        decided.stream().limit(PAST_SHOWN).map(CallView::from).toList());
  }
}
