package ai.tradepilot.analysis.priceaction;

/** The price action setups the reader knows, in the order it looks for them. */
public enum PriceActionSetupKind {
  /**
   * Price pokes through a key level, takes the stops resting there, and closes back on the other
   * side with a rejection: the move was a trap and price tends to run the other way.
   */
  LIQUIDITY_SWEEP,
  /**
   * Price broke a key level a few candles ago, came back to it, and it held from the other side.
   */
  BREAK_RETEST,
  /** A big candle closes through a key level or the last swing point. */
  MOMENTUM_BREAK,
  /** In a rising (falling) structure, a pullback ends with a buyers' (sellers') candle. */
  TREND_CONTINUATION
}
