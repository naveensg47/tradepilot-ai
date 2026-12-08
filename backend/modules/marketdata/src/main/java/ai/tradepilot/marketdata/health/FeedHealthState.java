package ai.tradepilot.marketdata.health;

/** Whether live prices are fast enough to open a trade on. */
public enum FeedHealthState {
  /** Prices are fresh: entries are allowed (as far as the feed is concerned). */
  HEALTHY,
  /** Prices lag, have stopped, or the clock is wrong: no new entries until healthy for 30 s. */
  PAUSED
}
