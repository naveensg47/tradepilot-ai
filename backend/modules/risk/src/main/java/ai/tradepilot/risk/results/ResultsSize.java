package ai.tradepilot.risk.results;

import java.math.BigDecimal;

/**
 * What the recent results of a market and trade type mean for its size (ADR-0138).
 *
 * @param share share of the usual size, above 0 and at most 1; 1 when nothing is cut
 * @param basis which trades were judged
 * @param trades how many of the newest trades the average covers
 * @param winners how many of them made money after fees
 * @param averageR their average result in multiples of the risk, or {@code null} without trades
 */
public record ResultsSize(
    BigDecimal share, Basis basis, int trades, int winners, BigDecimal averageR) {

  /** The usual size with nothing judged: the rule is off or does not apply to the trade. */
  public static final ResultsSize USUAL =
      new ResultsSize(BigDecimal.ONE, Basis.TOO_FEW, 0, 0, null);

  /** Which trades a size was judged by. */
  public enum Basis {
    /** The market's trades of the same type. */
    TYPE,
    /** All of the market's trades, because the type has too few of its own. */
    MARKET,
    /** Too few closed trades to judge, so the usual size. */
    TOO_FEW
  }

  /** Returns {@code true} when the recent results shrink new trades. */
  public boolean cut() {
    return share.compareTo(BigDecimal.ONE) < 0;
  }

  /**
   * The same judgement with another share.
   *
   * @param other the share to use
   * @return the copy
   */
  ResultsSize withShare(BigDecimal other) {
    return new ResultsSize(other, basis, trades, winners, averageR);
  }

  /**
   * The reason in plain words, for the trade's history and the log.
   *
   * @return for example {@code its last 10 trades lost money after fees (3 won)}, or {@code null}
   *     when nothing is cut
   */
  public String why() {
    if (!cut()) {
      return null;
    }
    String whose = basis == Basis.TYPE ? "this market and trade type's" : "this market's";
    String how =
        averageR != null && averageR.signum() < 0
            ? "lost money after fees"
            : "have not made up for earlier losses yet";
    return "%s last %d trades %s (%d won)".formatted(whose, trades, how, winners);
  }
}
