package ai.tradepilot.analysis.levels;

import java.util.Locale;

/**
 * How one instrument behaved at its support and resistance levels over the last weeks (ADR-0122),
 * counted from closed candles. A "test" is price arriving at a level it had left alone for hours;
 * it turned back or broke depending on which side it moved one hourly range to first.
 *
 * @param days days counted
 * @param tests decided tests
 * @param withTrend tests where a break would follow the 1h and 4h trend
 * @param againstTrend tests where a break would go against both trends
 * @param weakBreaks closes beyond a level on less volume than normal
 * @param strongBreaks closes beyond a level on at least twice the normal volume
 * @param pokeTypical how far price went past a level that then held: the median, in hourly ranges
 * @param pokeWide the same for the deepest quarter, in hourly ranges
 */
public record LevelHabits(
    int days,
    int tests,
    Share withTrend,
    Share againstTrend,
    Share weakBreaks,
    Share strongBreaks,
    double pokeTypical,
    double pokeWide) {

  /** Fewer cases than this are not quoted: the share would be mostly luck. */
  public static final int MIN_CASES = 30;

  /**
   * How often something happened.
   *
   * @param cases how many times it could have
   * @param hits how many times it did
   */
  public record Share(int cases, int hits) {

    /** {@code true} when there are enough cases to quote. */
    public boolean usable() {
      return cases >= MIN_CASES;
    }

    /** The share in whole percent, 0 without cases. */
    public int percent() {
      return cases == 0 ? 0 : (int) Math.round(100.0 * hits / cases);
    }
  }

  /**
   * The habits as plain lines for the AI; lines without enough cases are left out.
   *
   * @param hourlyRange the average hourly range now, in points
   * @return lines starting with "- ", or an empty string
   */
  public String describe(double hourlyRange) {
    if (tests < MIN_CASES) {
      return "";
    }
    StringBuilder text = new StringBuilder(512);
    text.append(f("- measured on this market, last %d days, %d level tests:%n", days, tests));
    if (withTrend.usable() && againstTrend.usable()) {
      text.append(
          f(
              "  - levels broke %d%% of the time when the break went with the 1h and 4h trend, %d%%"
                  + " when it went against both%n",
              withTrend.percent(), againstTrend.percent()));
    }
    if (weakBreaks.usable() && strongBreaks.usable()) {
      text.append(
          f(
              "  - after a 15m close beyond a level, price came back to it within 4 hours %d%% of the"
                  + " time on weak volume, %d%% on strong volume (2x normal or more)%n",
              weakBreaks.percent(), strongBreaks.percent()));
    }
    if (pokeTypical > 0) {
      text.append(
          f(
              "  - levels that held were still overshot by about %.1f points (a quarter of the time"
                  + " by %.1f or more): a stop closer than that is hit even when the idea is right%n",
              pokeTypical * hourlyRange, pokeWide * hourlyRange));
    }
    return text.toString();
  }

  /** Formats with a fixed locale so decimals always use a dot. */
  private static String f(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }
}
