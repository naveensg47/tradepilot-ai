package ai.tradepilot.backtest.research.search;

/** How a strategy did on the months it never saw while it was chosen (ADR-0030). */
public enum Verdict {
  /**
   * Every check passed: enough trades on unseen months, positive after fees, steady across
   * quarters, and better than the best of all tries would be by luck alone (ADR-0150).
   */
  HELD_UP,
  /**
   * Positive on unseen months (at least 0.03R a trade), but too few trades, too uneven, or luck
   * could do it.
   */
  PROMISING,
  /** Lost money, or made too little, on unseen months. */
  FAILED
}
