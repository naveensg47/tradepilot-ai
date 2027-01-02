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
  /**
   * An hourly close beyond the 5-day high or low, joined by a fixed rule, not the AI (ADR-0130).
   */
  MULTI_DAY_BREAKOUT,
  /** A turn back into a sideways range, traded by a fixed rule on trial, not the AI (ADR-0146). */
  RANGE_TRIAL,
  /** The first move after the biggest US news, joined by a fixed rule, not the AI (ADR-0168). */
  NEWS_FIRST_MOVE,
  /**
   * Gold coming back when the world's gold market opens again, a fixed rule, not the AI (ADR-0209).
   */
  GOLD_NIGHT_RETURN,
  /** No setup. */
  NONE;

  /**
   * Whether a fixed rule makes these trades without asking the AI, so they say nothing about how
   * good the AI's calls are.
   *
   * @return {@code true} for {@link #MULTI_DAY_BREAKOUT}, {@link #RANGE_TRIAL}, {@link
   *     #NEWS_FIRST_MOVE} and {@link #GOLD_NIGHT_RETURN}
   */
  public boolean byFixedRule() {
    return this == MULTI_DAY_BREAKOUT
        || this == RANGE_TRIAL
        || this == NEWS_FIRST_MOVE
        || this == GOLD_NIGHT_RETURN;
  }
}
