package ai.tradepilot.analysis.levels;

import java.util.Locale;

/**
 * The facts about one level near the price (ADR-0122).
 *
 * @param price the level
 * @param resistance {@code true} when price tests it from below
 * @param previousDay {@code true} when it is yesterday's high or low
 * @param state where price stands at it now
 * @param tests how often it was tested in the last ten days
 * @param held how many of those tests turned back
 * @param volumeRatio volume of the candle that went through it, times normal; 0 when none did
 * @param nextBeyond the next level past it, 0 when none is known
 * @param nextBack the next level on the side price comes from, 0 when none is known
 * @param trend 1 when a break would follow the 1h and 4h trend, -1 against both, 0 mixed
 */
public record LevelOutlook(
    double price,
    boolean resistance,
    boolean previousDay,
    LevelState state,
    int tests,
    int held,
    double volumeRatio,
    double nextBeyond,
    double nextBack,
    int trend) {

  /**
   * The level as one plain line for the AI.
   *
   * @param now the price now
   * @return a line starting with "- "
   */
  public String describe(double now) {
    StringBuilder text = new StringBuilder(256);
    text.append(
        f(
            "- %s %s%s, %s points %s: ",
            resistance ? "resistance" : "support",
            num(price),
            previousDay ? (resistance ? " (yesterday's high)" : " (yesterday's low)") : "",
            num(Math.abs(price - now)),
            price >= now ? "above" : "below"));
    String through = resistance ? "above" : "below";
    text.append(
        switch (state) {
          case AHEAD -> "not reached yet";
          case TESTING -> "price is testing it now";
          case POKED_BACK ->
              f(
                  "price went %s it in the last 2 hours and closed back (possible fake breakout;"
                      + " volume %.1fx normal)",
                  through, volumeRatio);
          case JUST_BROKEN ->
              f(
                  "price closed %s it in the last 2 hours and is still there (not proven yet;"
                      + " volume %.1fx normal)",
                  through, volumeRatio);
        });
    if (tests > 0) {
      text.append(f("; tested %d times in 10 days, held %d", tests, held));
    }
    text.append(
        switch (trend) {
          case 1 -> "; a break goes with the 1h and 4h trend";
          case -1 -> "; a break goes against the 1h and 4h trend";
          default -> "; the 1h and 4h trends are mixed";
        });
    text.append(
        nextBeyond > 0
            ? f(
                "; if it breaks, next level %s (%s points on)",
                num(nextBeyond), num(Math.abs(nextBeyond - price)))
            : "; if it breaks, no known level beyond");
    if (nextBack > 0) {
      text.append(
          f(
              "; if it turns back, next level %s (%s points)",
              num(nextBack), num(Math.abs(nextBack - price))));
    }
    return text.append('\n').toString();
  }

  /** A price with at most two decimals. */
  private static String num(double value) {
    return java.math.BigDecimal.valueOf(value)
        .setScale(2, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString();
  }

  /** Formats with a fixed locale so decimals always use a dot. */
  private static String f(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }
}
