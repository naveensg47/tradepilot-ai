package ai.tradepilot.backtest.research.search;

/** How a strategy did on the months it never saw while it was chosen (ADR-0030). */
public enum Verdict {
  /** Enough trades on unseen months, positive after fees, steady across quarters. */
  HELD_UP,
  /** Positive on unseen months (at least 0.03R a trade), but too few trades or too uneven yet. */
  PROMISING,
  /** Lost money, or made too little, on unseen months. */
  FAILED
}
