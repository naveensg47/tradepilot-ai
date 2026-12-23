package ai.tradepilot.analysis.ask;

import ai.tradepilot.analysis.judge.AiCallInfo;
import java.math.BigDecimal;

/**
 * What the AI answered (ADR-0125).
 *
 * @param text the answer in plain words, {@code null} when unavailable
 * @param changesMind what would change the AI's mind, {@code null} when it does not apply
 * @param call the AI call's model and tokens, {@code null} when no call was made
 * @param costDollars what the call cost, zero when nothing was billed
 * @param unavailable why there is no answer ({@code null} when there is one)
 */
public record ChartAnswer(
    String text, String changesMind, AiCallInfo call, BigDecimal costDollars, String unavailable) {

  /**
   * No answer.
   *
   * @param reason why, in words for the log and the page
   * @param call the failed call, or {@code null}
   * @param costDollars what the failed call still cost
   * @return the result
   */
  public static ChartAnswer unavailable(String reason, AiCallInfo call, BigDecimal costDollars) {
    return new ChartAnswer(null, null, call, costDollars, reason);
  }

  /** Returns {@code true} when the AI answered. */
  public boolean answered() {
    return unavailable == null;
  }

  /** Returns {@code true} when the call was billed, answered or not. */
  public boolean billed() {
    return call != null && call.inputTokens() + call.outputTokens() > 0;
  }
}
