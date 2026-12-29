package ai.tradepilot.analysis.secondlook;

import ai.tradepilot.analysis.judge.AiCallInfo;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * The AI's second look at a waiting trade (ADR-0134).
 *
 * @param verdict enter, skip, or no answer
 * @param reason what changed since the plan, or why there is no answer; one plain sentence
 * @param call the AI call's model and tokens, {@code null} when no call was made
 * @param costDollars what the call cost, zero when nothing was billed
 */
public record SecondLookAnswer(
    SecondLookVerdict verdict, String reason, AiCallInfo call, BigDecimal costDollars) {

  /** Rejects missing values. */
  public SecondLookAnswer {
    Objects.requireNonNull(verdict, "verdict");
    Objects.requireNonNull(reason, "reason");
    costDollars = costDollars == null ? BigDecimal.ZERO : costDollars;
  }

  /**
   * No answer.
   *
   * @param why the reason, for the log and the page
   * @param call the failed call, or {@code null}
   * @param costDollars what the failed call still cost
   * @return the result
   */
  public static SecondLookAnswer none(String why, AiCallInfo call, BigDecimal costDollars) {
    return new SecondLookAnswer(SecondLookVerdict.NO_ANSWER, why, call, costDollars);
  }
}
