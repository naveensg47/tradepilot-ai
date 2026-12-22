package ai.tradepilot.analysis.ask;

/**
 * Port: answers a trader's question about a chart (ADR-0125). A failure comes back as {@link
 * ChartAnswer#unavailable}, never thrown.
 */
public interface ChartAnswerer {

  /**
   * Answers one question with one AI call, inside the daily AI budget.
   *
   * @param request the facts, the conversation so far and the question
   * @return the answer, or why there is none
   */
  ChartAnswer answer(ChartQuestionRequest request);
}
