package ai.tradepilot.indexes;

/**
 * The three kinds of paper trade in weekly options (ADR-0198). Each runs the best candidate found
 * on past prices. None is proven; the texts say so to the trader.
 */
public enum PaperType {
  /** Minutes to an hour: buys an option when the price pushes on in the day's direction. */
  SCALP(
      "Push with the day",
      "About break-even. On real Nifty option prices from 2017 to 2020 it won 44 in 100 trades and"
          + " made about 1% of the money at risk per trade, which can be luck.",
      12),
  /** Until 15:10: sells an option spread against the day's direction. */
  INTRADAY(
      "Sell the other side",
      "The best one so far, not proven. On real Nifty option prices from 2017 to 2020 it won 60 in"
          + " 100 trades and made about 2.5% of the money at risk per trade. A rougher test on 2024"
          + " to 2026 lost about 1%.",
      5),
  /** Up to a week: buys an option spread on the side of the 50-day trend. */
  SWING(
      "Trend spread",
      "Uncertain. On real Nifty option prices from 2017 to 2020 it won 41 in 100 trades and made"
          + " about 24% of the money at risk per trade, but it was the best of 140 versions. On"
          + " estimated prices since 2024 it made nothing on Nifty and about 12% on Sensex.",
      1);

  private final String strategy;
  private final String pastTest;
  private final int perDay;

  /**
   * @param strategy name of the rule
   * @param pastTest what past prices said, in plain words
   * @param perDay most trades a day on one index, as tested
   */
  PaperType(String strategy, String pastTest, int perDay) {
    this.strategy = strategy;
    this.pastTest = pastTest;
    this.perDay = perDay;
  }

  /**
   * @return name of the rule
   */
  public String strategy() {
    return strategy;
  }

  /**
   * @return what past prices said, in plain words
   */
  public String pastTest() {
    return pastTest;
  }

  /** Most trades a day on one index. */
  int perDay() {
    return perDay;
  }
}
