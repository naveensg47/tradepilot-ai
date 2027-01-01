package ai.tradepilot.workshop;

import java.time.Instant;
import java.util.List;

/**
 * A strategy the search picked, with everything that speaks for and against it.
 *
 * @param card the strategy
 * @param verdict the judgement
 * @param from start of the prices it was tried on
 * @param split the older part before this moment chose it, the newer part judged it
 * @param to end of the prices
 * @param older results on the older part
 * @param unseen results on the newer part
 * @param luckPct how often the best of all tries would look as good without any skill, in percent,
 *     or {@code null} with too few trades to tell
 * @param checks the checks behind the verdict
 * @param curve running sum of results over the whole time
 */
public record Finding(
    StrategyCard card,
    Verdict verdict,
    Instant from,
    Instant split,
    Instant to,
    Slice older,
    Slice unseen,
    Double luckPct,
    List<Check> checks,
    List<Point> curve) {

  /**
   * One check.
   *
   * @param code its name, for example {@code BEATS_LUCK}
   * @param passed whether it passed
   * @param detail the numbers in plain words
   */
  public record Check(String code, boolean passed, String detail) {}

  /**
   * The running sum after a trade.
   *
   * @param t epoch seconds
   * @param r sum of results
   */
  public record Point(long t, double r) {}
}
