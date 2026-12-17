package ai.tradepilot.analysis.gameplan;

/**
 * Port: writes the day's game plan from the morning's facts (ADR-0080). The Claude adapter makes
 * one AI call; any failure comes back as {@link GamePlanNotes#unavailable}, never thrown, so the
 * plan still shows the news times and market opens code already knows.
 */
public interface GamePlanWriter {

  /**
   * Reads the morning's facts and writes the plan.
   *
   * @param facts each market's charts, levels, news and market inputs, and the day's news times
   * @return the plan, or why none could be written
   */
  GamePlanNotes write(String facts);
}
