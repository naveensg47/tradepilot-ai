package ai.tradepilot.analysis.secondlook;

/**
 * Port: checks a waiting trade once more at the moment its price is reached (ADR-0134). A failure
 * comes back as {@link SecondLookVerdict#NO_ANSWER}, never thrown.
 */
public interface SecondLookJudge {

  /**
   * Takes one quick look with one AI call, inside the daily AI budget.
   *
   * @param facts the plan, what happened since and the market now
   * @return the verdict
   */
  SecondLookAnswer look(String facts);
}
