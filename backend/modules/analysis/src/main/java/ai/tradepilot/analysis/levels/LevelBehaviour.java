package ai.tradepilot.analysis.levels;

/** What the AI expects price to do when it reaches a level (ADR-0122). */
public enum LevelBehaviour {
  /** Price reaches the level and turns back from it. */
  TURN_BACK,
  /** Price goes through the level and carries on. */
  BREAK,
  /** Price pokes through the level, takes the stops there and comes back: a trap. */
  FAKE_BREAK
}
