package ai.tradepilot.tracker;

/** Where the price behind a tracker step came from, stored in {@code signal_event.source}. */
public enum PriceSource {
  /** A streamed live price. */
  LIVE,
  /** A stored candle, replayed after the application was down. */
  CANDLE_REPLAY
}
