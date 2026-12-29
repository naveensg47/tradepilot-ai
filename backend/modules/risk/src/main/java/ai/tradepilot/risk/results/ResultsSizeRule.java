package ai.tradepilot.risk.results;

import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Sizes a trade by how its market and type did lately (ADR-0138). Pure, so every case is
 * unit-tested.
 *
 * <p>The type's own trades are judged when there are enough of them, else all of the market's. The
 * size is halved once the average of the newest trades falls below {@code cutBelowR} and comes back
 * once it reaches {@code restoreAtR}. Whether it is cut now is worked out by replaying the trades
 * in order, so nothing has to be stored and a restart changes nothing.
 *
 * <p>Good results never raise the size: in the study behind the ADR, trades after a good run did no
 * better than the others.
 */
public final class ResultsSizeRule {

  private ResultsSizeRule() {}

  /**
   * Judges one market and trade type.
   *
   * @param style the new trade's type, or {@code null} when it has none
   * @param newestFirst the market's closed trades, newest first
   * @param s the thresholds
   * @return the share of the usual size and what it is based on
   */
  public static ResultsSize judge(
      TradingStyle style, List<TradeResult> newestFirst, ResultsSizeSettings s) {
    if (!s.enabled()) {
      return ResultsSize.USUAL;
    }
    List<BigDecimal> market = newestFirst.reversed().stream().map(TradeResult::resultR).toList();
    List<BigDecimal> own =
        style == null
            ? List.of()
            : newestFirst.reversed().stream()
                .filter(t -> t.style() == style)
                .map(TradeResult::resultR)
                .toList();
    if (own.size() >= s.minTrades()) {
      return judge(own, ResultsSize.Basis.TYPE, s);
    }
    return market.size() >= s.minTrades()
        ? judge(market, ResultsSize.Basis.MARKET, s)
        : judge(market, ResultsSize.Basis.TOO_FEW, s);
  }

  /** Replays the trades, oldest first, and reports the newest window. */
  private static ResultsSize judge(
      List<BigDecimal> oldestFirst, ResultsSize.Basis basis, ResultsSizeSettings s) {
    boolean cut = false;
    for (int end = s.minTrades(); end <= oldestFirst.size(); end++) {
      BigDecimal average = average(window(oldestFirst, end, s));
      cut = average.compareTo(cut ? s.restoreAtR() : s.cutBelowR()) < 0;
    }
    List<BigDecimal> newest = window(oldestFirst, oldestFirst.size(), s);
    return new ResultsSize(
        cut ? s.share() : BigDecimal.ONE,
        basis,
        newest.size(),
        (int) newest.stream().filter(r -> r.signum() > 0).count(),
        newest.isEmpty() ? null : average(newest));
  }

  /** The newest trades before {@code end}, at most a window of them. */
  private static List<BigDecimal> window(
      List<BigDecimal> oldestFirst, int end, ResultsSizeSettings s) {
    return oldestFirst.subList(Math.max(0, end - s.window()), end);
  }

  /** The plain average, to four decimals. */
  private static BigDecimal average(List<BigDecimal> results) {
    return results.stream()
        .reduce(BigDecimal.ZERO, BigDecimal::add)
        .divide(BigDecimal.valueOf(results.size()), 4, RoundingMode.HALF_UP);
  }
}
