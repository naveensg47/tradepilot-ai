package ai.tradepilot.analysis.levels;

/** Where price stands at a level right now (ADR-0122). */
public enum LevelState {
  /** Price has not reached it in the last hours. */
  AHEAD,
  /** Price is at the level now. */
  TESTING,
  /** Price went through it in the last hours and closed back: possibly a fake breakout. */
  POKED_BACK,
  /** Price closed through it in the last hours and is still beyond it: not proven yet. */
  JUST_BROKEN
}
