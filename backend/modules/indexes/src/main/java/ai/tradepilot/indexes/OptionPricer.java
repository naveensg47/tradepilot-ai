package ai.tradepilot.indexes;

/**
 * Estimates what an index option costs, for as long as no real prices are connected: the
 * Black-Scholes formula without interest. On real Nifty prices of 2017 to 2020 it came close on
 * average, but a single price can be off by a tenth or more.
 */
final class OptionPricer {

  /** Share of a day's movement that happens while the exchange is closed, measured 2024 to 2026. */
  private static final double OVERNIGHT = 0.35;

  private static final double TRADING_DAYS_PER_YEAR = 252;
  private static final double MINUTES_PER_DAY = 375;

  private OptionPricer() {}

  /**
   * Time until expiry in years, counted in trading time: an evening is worth less than a day.
   *
   * @param daysAfter trading days after today, up to and including the expiry day
   * @param minute minutes since 9:15
   * @return years, never negative
   */
  static double years(int daysAfter, double minute) {
    double today = (1 - OVERNIGHT) * (1 - Math.clamp(minute / MINUTES_PER_DAY, 0, 1));
    return (daysAfter + today) / TRADING_DAYS_PER_YEAR;
  }

  /**
   * Price of an option in index points.
   *
   * @param spot index price
   * @param strike strike
   * @param volatility yearly movement as a share, for example 0.12
   * @param years time until expiry
   * @param call whether it earns when the index rises
   * @return the price; at expiry only what the option is worth then
   */
  static double price(double spot, double strike, double volatility, double years, boolean call) {
    double sign = call ? 1 : -1;
    double spread = volatility * Math.sqrt(Math.max(0, years));
    if (spread < 1e-9) {
      return Math.max(0, sign * (spot - strike));
    }
    double d1 = Math.log(spot / strike) / spread + spread / 2;
    double value = sign * (spot * normal(sign * d1) - strike * normal(sign * (d1 - spread)));
    return Math.max(0, value);
  }

  /** Share of a normal distribution below x (Abramowitz and Stegun 26.2.17, error below 1e-7). */
  static double normal(double x) {
    double t = 1 / (1 + 0.2316419 * Math.abs(x));
    double tail =
        Math.exp(-x * x / 2)
            / Math.sqrt(2 * Math.PI)
            * t
            * (0.319381530
                + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))));
    return x >= 0 ? 1 - tail : tail;
  }
}
