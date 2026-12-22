package ai.tradepilot.signal.levelcalls;

/** How a level call turned out (ADR-0122). */
public enum LevelCallResult {
  /** Price has not reached the level yet. */
  WAITING,
  /** Price reached the level; neither side has won yet. */
  AT_LEVEL,
  /** Price reached the called target first. */
  RIGHT,
  /** Price went the same distance the other way first. */
  WRONG,
  /** Price never reached the level in time, or did nothing clear there. */
  NOT_TESTED;

  /** {@code true} once the call counts in the record. */
  public boolean decided() {
    return this == RIGHT || this == WRONG;
  }

  /** {@code true} while the call can still change. */
  public boolean open() {
    return this == WAITING || this == AT_LEVEL;
  }
}
