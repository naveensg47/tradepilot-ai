package ai.tradepilot.analysis.judge;

/** The kind of setup the AI recognised. Recorded so results can later be compared per type. */
public enum SetupType {
  /** Entry on a pullback within an established trend. */
  TREND_PULLBACK,
  /** Price leaving a range or level with momentum. */
  BREAKOUT,
  /** Fade at the edge of a range back towards its middle. */
  RANGE_REVERSAL,
  /** Continuation of a strong move without a pullback. */
  MOMENTUM_CONTINUATION,
  /** Stops taken beyond a key level, then price closed back: a trap, trade the other way. */
  LIQUIDITY_SWEEP,
  /** A broken level retested from the other side and held. */
  BREAK_RETEST,
  /** A clean breakout of the opening range right after the London or New York open (ADR-0074). */
  OPENING_BREAKOUT,
  /** A poke beyond the opening range that closed back inside: trade the other way (ADR-0074). */
  OPENING_FAKEOUT,
  /** After a big news release, a strong close beyond the first 5 minute spike (ADR-0078). */
  NEWS_FOLLOW_THROUGH,
  /** After a big news release, the spike fully given back: trade the other way (ADR-0078). */
  NEWS_REVERSAL,
  /** No setup. */
  NONE
}
