package ai.tradepilot.context.macro;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/**
 * The latest value of one macro market and how it moved (ADR-0047).
 *
 * @param market which market
 * @param last last price (or yield in percent)
 * @param previousClose the previous session's close
 * @param hourAgo the price about an hour before {@code asOf}, or {@code null}
 * @param asOf time of the last price
 */
public record MacroQuote(
    MacroSettings.Market market,
    BigDecimal last,
    BigDecimal previousClose,
    BigDecimal hourAgo,
    Instant asOf) {

  /** Prices older than this carry their age, so the AI does not take them for live. */
  static final Duration SAY_AGE_AFTER = Duration.ofMinutes(10);

  /** Prices below this, such as currencies, need four decimals to show a move. */
  private static final BigDecimal SMALL_PRICE = BigDecimal.TEN;

  /**
   * One line for the AI, for example {@code "- US dollar index 99.12: -0.28% today, -0.05% in the
   * last hour, price 31 min old (a falling dollar usually lifts gold...)"}. The age is left out for
   * a live price.
   *
   * @param now the read time
   * @return the line
   */
  public String line(Instant now) {
    String today = change(previousClose);
    String hour = hourAgo == null ? "" : ", " + change(hourAgo) + " in the last hour";
    return String.format(
        Locale.ROOT,
        "- %s %s%s: %s today%s%s (%s)",
        market.name(),
        last.setScale(decimals(), RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(),
        market.yield() ? "%" : "",
        today,
        hour,
        age(now),
        market.note());
  }

  /** Decimals shown: three for yields, four for small prices such as currencies, otherwise two. */
  private int decimals() {
    if (market.yield()) {
      return 3;
    }
    return last.compareTo(SMALL_PRICE) < 0 ? 4 : 2;
  }

  /** ", price 31 min old", or nothing while the price is fresh. */
  private String age(Instant now) {
    Duration old = Duration.between(asOf, now);
    return old.compareTo(SAY_AGE_AFTER) < 0 ? "" : ", price " + old.toMinutes() + " min old";
  }

  /** Change from a reference: percent for prices, basis points for yields. */
  private String change(BigDecimal from) {
    if (from == null || from.signum() == 0) {
      return "n/a";
    }
    BigDecimal diff = last.subtract(from);
    if (market.yield()) {
      BigDecimal bp = diff.movePointRight(2).setScale(1, RoundingMode.HALF_UP);
      return signed(bp) + " bp";
    }
    BigDecimal pct = diff.divide(from, 6, RoundingMode.HALF_UP).movePointRight(2);
    return signed(pct.setScale(2, RoundingMode.HALF_UP)) + "%";
  }

  /** "+0.12" or "-0.30". */
  private static String signed(BigDecimal v) {
    String text = v.stripTrailingZeros().toPlainString();
    return v.signum() > 0 ? "+" + text : text;
  }
}
