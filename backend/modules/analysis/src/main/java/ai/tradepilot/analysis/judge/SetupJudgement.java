package ai.tradepilot.analysis.judge;

import ai.tradepilot.common.domain.Direction;
import java.util.List;
import java.util.Objects;

/**
 * The AI's validated verdict on a setup. It says <i>whether</i> and <i>which way</i>, and why; it
 * carries no prices and no size, because code computes those (ADR-0014).
 *
 * @param trade {@code true} when the AI sees a setup worth taking now
 * @param direction trade direction, {@code null} when {@code trade} is false
 * @param setupType kind of setup, {@link SetupType#NONE} when {@code trade} is false
 * @param conviction 1 (weak) to 5 (very strong)
 * @param invalidation what would prove the idea wrong, in words
 * @param reasoning short explanation shown on AI Insights
 * @param keyFactors the few facts that mattered most
 * @param summary one plain-language sentence for everyday traders, shown first on AI Insights;
 *     {@code null} for decisions made before prompt {@code setup-judge-v2}
 */
public record SetupJudgement(
    boolean trade,
    Direction direction,
    SetupType setupType,
    int conviction,
    String invalidation,
    String reasoning,
    List<String> keyFactors,
    String summary) {

  /** Enforces internal consistency, so an invalid verdict can never reach the signal stage. */
  public SetupJudgement {
    Objects.requireNonNull(setupType, "setupType");
    Objects.requireNonNull(reasoning, "reasoning");
    keyFactors = keyFactors == null ? List.of() : List.copyOf(keyFactors);
    summary = summary == null || summary.isBlank() ? null : summary.strip();
    if (conviction < 1 || conviction > 5) {
      throw new IllegalArgumentException("conviction must be 1-5, was " + conviction);
    }
    if (trade && (direction == null || setupType == SetupType.NONE)) {
      throw new IllegalArgumentException("a trade needs a direction and a setup type");
    }
    if (!trade && direction != null) {
      throw new IllegalArgumentException("no-trade verdict must not carry a direction");
    }
  }
}
