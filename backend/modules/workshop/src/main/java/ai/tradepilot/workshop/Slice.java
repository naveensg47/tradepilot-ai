package ai.tradepilot.workshop;

import java.util.List;

/**
 * Trades of one stretch of time in numbers. Results are shares of the money at risk, after costs.
 *
 * @param trades how many
 * @param won how many made money
 * @param average average result of one trade
 * @param total sum of results
 * @param worstDip largest fall of the running sum from a high
 */
public record Slice(int trades, int won, double average, double total, double worstDip) {

  /**
   * Adds trades up.
   *
   * @param all the trades, oldest first
   * @return the numbers
   */
  public static Slice of(List<PlayedTrade> all) {
    int won = 0;
    double total = 0;
    double peak = 0;
    double dip = 0;
    for (PlayedTrade t : all) {
      won += t.r() > 0 ? 1 : 0;
      total += t.r();
      peak = Math.max(peak, total);
      dip = Math.max(dip, peak - total);
    }
    return new Slice(all.size(), won, all.isEmpty() ? 0 : total / all.size(), total, dip);
  }
}
