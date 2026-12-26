package ai.tradepilot.signal.tradereview;

import ai.tradepilot.analysis.tradereview.TradeCause;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Finds what keeps repeating over many reviewed trades of one market (ADR-0135). Pure logic. One
 * trade proves little, so nothing is named before it happened {@link #MIN_TIMES} times.
 */
public final class TradePatterns {

  /** Times something must have happened before it is named. */
  static final int MIN_TIMES = 3;

  private TradePatterns() {}

  /**
   * The patterns of one market.
   *
   * @param reviews its reviewed trades
   * @param followHours hours the price is followed after an exit
   * @return plain sentences, measured ones first; empty when nothing repeats
   */
  public static List<String> of(List<TradeReview> reviews, long followHours) {
    List<String> found = new ArrayList<>();
    List<TradeReview> lost = reviews.stream().filter(r -> r.trade().lost()).toList();

    // "Reached target 1 after the stop" is counted only for trades that never reached it before.
    List<TradeReview> stopped =
        lost.stream()
            .filter(r -> r.trade().stoppedOut() && !r.trade().target1Hit() && r.after() != null)
            .toList();
    add(
        found,
        stopped.stream().filter(r -> r.after().target1()).count(),
        stopped.size(),
        "%d of %d trades that hit the stop went on to reach target 1 within "
            + followHours
            + " hours.");

    List<TradeReview> measured = lost.stream().filter(r -> share(r) != null).toList();
    add(
        found,
        measured.stream().filter(r -> share(r) < 0.25).count(),
        measured.size(),
        "%d of %d losing trades never got a quarter of the way to target 1.");
    add(
        found,
        measured.stream().filter(r -> share(r) >= 0.6).count(),
        measured.size(),
        "%d of %d losing trades got more than halfway to target 1 and then turned back.");

    Map<TradeCause, Integer> causes = new EnumMap<>(TradeCause.class);
    List<TradeReview> judged = reviews.stream().filter(r -> r.cause() != null).toList();
    judged.stream()
        .filter(r -> r.cause().mistake())
        .forEach(r -> causes.merge(r.cause(), 1, Integer::sum));
    causes.entrySet().stream()
        .sorted(Map.Entry.<TradeCause, Integer>comparingByValue().reversed())
        .forEach(e ->
            add(
                found,
                e.getValue(),
                judged.size(),
                "%d of %d reviewed trades: " + e.getKey().text() + "."));
    return found;
  }

  /** Adds a sentence once it happened often enough. */
  private static void add(List<String> found, long times, int of, String sentence) {
    if (times >= MIN_TIMES) {
      found.add(sentence.formatted(times, of));
    }
  }

  /** How much of the way to target 1 the price got at best, or {@code null} when unknown. */
  private static Double share(TradeReview r) {
    ClosedTrade t = r.trade();
    if (r.best() == null || t.target1() == null) {
      return null;
    }
    BigDecimal way = t.gain(t.entry(), t.target1());
    return way.signum() <= 0 ? null : r.best().doubleValue() / way.doubleValue();
  }
}
