package ai.tradepilot.common.strategy;

/** A finished trade as the comparison with luck sees it: when it began and what it made. */
public interface TimedResult {

  /**
   * When it was entered.
   *
   * @return epoch seconds
   */
  long entryTime();

  /**
   * What it made after costs, as a multiple of the money at risk.
   *
   * @return for example {@code -1} for a full loss
   */
  double r();
}
