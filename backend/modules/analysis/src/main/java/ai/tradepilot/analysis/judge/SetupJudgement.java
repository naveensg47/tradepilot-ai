package ai.tradepilot.analysis.judge;

import ai.tradepilot.analysis.levels.LevelCall;
import ai.tradepilot.common.domain.Direction;
import java.util.List;
import java.util.Objects;

/**
 * The AI's validated verdict on a setup. It says <i>whether</i> and <i>which way</i>, and why. When
 * the AI reads the market itself (ADR-0037) it also gives its own stop and targets, which code
 * checks; it never gives a size, because code computes that (ADR-0014).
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
 * @param plan the AI's own stop and targets (prompt {@code setup-judge-v6}), or {@code null}
 * @param readyTrades trades the AI expects may set up soon, armed by code (ADR-0039); empty when
 *     none
 * @param cancelReadyTrades numbers of earlier waiting ready trades the AI cancels; the others stay
 *     armed until they fire or expire (trade map, ADR-0061)
 * @param levelCalls what the AI expects at the next support and resistance (ADR-0122); empty for
 *     decisions made before prompt {@code setup-judge-v16}
 */
public record SetupJudgement(
    boolean trade,
    Direction direction,
    SetupType setupType,
    int conviction,
    String invalidation,
    String reasoning,
    List<String> keyFactors,
    String summary,
    AiTradePlan plan,
    List<ReadyTrade> readyTrades,
    List<Long> cancelReadyTrades,
    List<LevelCall> levelCalls) {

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
    plan = trade ? plan : null;
    readyTrades = readyTrades == null ? List.of() : List.copyOf(readyTrades);
    cancelReadyTrades = cancelReadyTrades == null ? List.of() : List.copyOf(cancelReadyTrades);
    levelCalls = levelCalls == null ? List.of() : List.copyOf(levelCalls);
  }

  /**
   * A verdict without level calls, as before ADR-0122.
   *
   * @param trade {@code true} when the AI sees a setup worth taking now
   * @param direction trade direction, {@code null} when {@code trade} is false
   * @param setupType kind of setup
   * @param conviction 1 (weak) to 5 (very strong)
   * @param invalidation what would prove the idea wrong
   * @param reasoning short explanation
   * @param keyFactors the few facts that mattered most
   * @param summary one plain-language sentence, or {@code null}
   * @param plan the AI's own stop and targets, or {@code null}
   * @param readyTrades trades the AI expects may set up soon
   * @param cancelReadyTrades numbers of earlier ready trades to cancel
   */
  public SetupJudgement(
      boolean trade,
      Direction direction,
      SetupType setupType,
      int conviction,
      String invalidation,
      String reasoning,
      List<String> keyFactors,
      String summary,
      AiTradePlan plan,
      List<ReadyTrade> readyTrades,
      List<Long> cancelReadyTrades) {
    this(
        trade,
        direction,
        setupType,
        conviction,
        invalidation,
        reasoning,
        keyFactors,
        summary,
        plan,
        readyTrades,
        cancelReadyTrades,
        List.of());
  }

  /**
   * A verdict that cancels no earlier ready trade, as before ADR-0061.
   *
   * @param trade {@code true} when the AI sees a setup worth taking now
   * @param direction trade direction, {@code null} when {@code trade} is false
   * @param setupType kind of setup
   * @param conviction 1 (weak) to 5 (very strong)
   * @param invalidation what would prove the idea wrong
   * @param reasoning short explanation
   * @param keyFactors the few facts that mattered most
   * @param summary one plain-language sentence, or {@code null}
   * @param plan the AI's own stop and targets, or {@code null}
   * @param readyTrades trades the AI expects may set up soon
   */
  public SetupJudgement(
      boolean trade,
      Direction direction,
      SetupType setupType,
      int conviction,
      String invalidation,
      String reasoning,
      List<String> keyFactors,
      String summary,
      AiTradePlan plan,
      List<ReadyTrade> readyTrades) {
    this(
        trade,
        direction,
        setupType,
        conviction,
        invalidation,
        reasoning,
        keyFactors,
        summary,
        plan,
        readyTrades,
        List.of());
  }

  /**
   * A verdict without ready trades, as before ADR-0039.
   *
   * @param trade {@code true} when the AI sees a setup worth taking now
   * @param direction trade direction, {@code null} when {@code trade} is false
   * @param setupType kind of setup
   * @param conviction 1 (weak) to 5 (very strong)
   * @param invalidation what would prove the idea wrong
   * @param reasoning short explanation
   * @param keyFactors the few facts that mattered most
   * @param summary one plain-language sentence, or {@code null}
   * @param plan the AI's own stop and targets, or {@code null}
   */
  public SetupJudgement(
      boolean trade,
      Direction direction,
      SetupType setupType,
      int conviction,
      String invalidation,
      String reasoning,
      List<String> keyFactors,
      String summary,
      AiTradePlan plan) {
    this(
        trade,
        direction,
        setupType,
        conviction,
        invalidation,
        reasoning,
        keyFactors,
        summary,
        plan,
        List.of());
  }

  /**
   * A verdict without prices of its own, as before ADR-0037.
   *
   * @param trade {@code true} when the AI sees a setup worth taking now
   * @param direction trade direction, {@code null} when {@code trade} is false
   * @param setupType kind of setup
   * @param conviction 1 (weak) to 5 (very strong)
   * @param invalidation what would prove the idea wrong
   * @param reasoning short explanation
   * @param keyFactors the few facts that mattered most
   * @param summary one plain-language sentence, or {@code null}
   */
  public SetupJudgement(
      boolean trade,
      Direction direction,
      SetupType setupType,
      int conviction,
      String invalidation,
      String reasoning,
      List<String> keyFactors,
      String summary) {
    this(
        trade,
        direction,
        setupType,
        conviction,
        invalidation,
        reasoning,
        keyFactors,
        summary,
        null);
  }
}
