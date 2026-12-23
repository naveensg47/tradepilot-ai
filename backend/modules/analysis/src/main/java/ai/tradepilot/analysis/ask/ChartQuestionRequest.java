package ai.tradepilot.analysis.ask;

import java.util.List;
import java.util.Objects;

/**
 * One question for the AI (ADR-0125).
 *
 * @param facts what code knows about the market and the AI's plan right now, as plain text
 * @param earlier the last few questions and answers of this conversation, oldest first
 * @param question what the trader asks now
 */
public record ChartQuestionRequest(String facts, List<Turn> earlier, String question) {

  /** Requires the facts and the question and copies the list. */
  public ChartQuestionRequest {
    Objects.requireNonNull(facts, "facts");
    Objects.requireNonNull(question, "question");
    earlier = earlier == null ? List.of() : List.copyOf(earlier);
  }

  /**
   * An earlier question with its answer, so "and if it breaks?" makes sense.
   *
   * @param question what the trader asked
   * @param answer what the AI said
   */
  public record Turn(String question, String answer) {

    /** Requires both parts. */
    public Turn {
      Objects.requireNonNull(question, "question");
      Objects.requireNonNull(answer, "answer");
    }
  }
}
