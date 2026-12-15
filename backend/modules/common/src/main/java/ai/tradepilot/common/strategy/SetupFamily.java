package ai.tradepilot.common.strategy;

/**
 * The kinds of code-detected setups a strategy can trade (Phase 3c, ADR-0030). Each family has a
 * small set of numeric parameters; {@code SetupRules} in the backtest module defines them exactly.
 */
public enum SetupFamily {
  /**
   * Trend (fast EMA above slow EMA) and a candle that dips to the fast EMA and closes back above.
   */
  TREND_PULLBACK,
  /** Close beyond the highest high (or lowest low) of the last N candles, in the trend's favour. */
  BREAKOUT,
  /** Fast EMA crossing the slow EMA. */
  EMA_CROSS,
  /**
   * RSI returning from an extreme (oversold back up for longs, overbought back down for shorts).
   */
  MEAN_REVERSION,
  /**
   * A candle runs past the recent low (or high), where stop orders sit, and closes back inside: the
   * sweep failed (ADR-0067).
   */
  SWEEP_RECLAIM,
  /**
   * In a trend (close beyond a slow EMA), RSI recovers from a shallow dip against it (ADR-0067).
   */
  TREND_DIP
}
