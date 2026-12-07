package ai.tradepilot.analysis.regime;

/**
 * The kind of market an instrument is in at a candle close (ADR-0015). Strategies work in one kind
 * of market and lose in another, so the label decides which playbook may trade, or none.
 */
public enum MarketRegime {
  /** Strong trend upwards: ADX high and EMA 50 rising. */
  TRENDING_UP,
  /** Strong trend downwards: ADX high and EMA 50 falling. */
  TRENDING_DOWN,
  /** No trend and narrow Bollinger bands: price swings between edges. */
  RANGING,
  /** Volatility shock or a price gap: stay out, no new trades. */
  CHAOTIC;

  /** Returns {@code true} for either trending label. */
  public boolean isTrending() {
    return this == TRENDING_UP || this == TRENDING_DOWN;
  }
}
