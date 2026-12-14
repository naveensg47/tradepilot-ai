package ai.tradepilot.backtest.mapreplay;

/** What happened to one idea in the replay. */
public enum ReplayOutcome {
  /** No candles were available for its time. */
  NO_DATA,
  /** The price never reached the trigger in the window. */
  NOT_TRIGGERED,
  /** The price reached the stop before the trigger (the live "stopped out first" rule). */
  STOPPED_FIRST,
  /** The price jumped past the trigger, beyond the no-chase limit. */
  CHASED,
  /** Entered; the candles ran out before an exit (a recent idea). Not counted in results. */
  STILL_OPEN,
  /** Entered and closed with a profit after costs. */
  WIN,
  /** Entered and closed with a loss after costs. */
  LOSS
}
