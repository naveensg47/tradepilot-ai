package ai.tradepilot.workshop;

/** How a strategy did on the prices it was not chosen on. */
public enum Verdict {
  /** Every check passed, also the one against luck. */
  HELD_UP,
  /** It made money on new prices and with higher costs, but another check failed. */
  PROMISING,
  /** It lost, or only low costs kept it in profit. */
  FAILED
}
