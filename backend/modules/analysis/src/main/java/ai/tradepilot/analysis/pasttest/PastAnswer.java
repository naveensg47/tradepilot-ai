package ai.tradepilot.analysis.pasttest;

import ai.tradepilot.analysis.judge.SetupJudgement;
import java.math.BigDecimal;

/**
 * The AI's answer to one {@link PastQuestion} (ADR-0137).
 *
 * @param key the question's key
 * @param judgement the read, as in live trading; {@code null} when there is no usable answer
 * @param chanceHigherPct the AI's chance, 0 to 100, that the price is higher after the forecast
 *     hours; {@code null} without a usable answer
 * @param problem why there is no usable answer, or {@code null}
 * @param askAgain {@code true} when the question was never answered and may be sent again
 * @param costDollars what the answer cost
 */
public record PastAnswer(
    String key,
    SetupJudgement judgement,
    Integer chanceHigherPct,
    String problem,
    boolean askAgain,
    BigDecimal costDollars) {

  /**
   * An answer that cannot be scored.
   *
   * @param key the question's key
   * @param problem why, in plain words
   * @param askAgain whether the question may be sent again
   * @param cost what it cost all the same
   * @return the answer
   */
  public static PastAnswer unusable(String key, String problem, boolean askAgain, BigDecimal cost) {
    return new PastAnswer(key, null, null, problem, askAgain, cost);
  }

  /** Returns {@code true} when the answer can be scored. */
  public boolean usable() {
    return judgement != null && chanceHigherPct != null;
  }
}
