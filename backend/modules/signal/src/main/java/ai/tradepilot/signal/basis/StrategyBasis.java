package ai.tradepilot.signal.basis;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.strategy.SetupFamily;

/**
 * What a taken, waiting or suggested trade is based on (ADR-0129).
 *
 * @param code the stored setup type or strategy kind, for example {@code BREAK_RETEST}
 * @param name its plain name
 * @param meaning what the strategy waits for, in one sentence
 * @param origin where the idea came from
 * @param originText the origin in plain words
 * @param reason why this trade, in the AI's words, or {@code null} when none was stored
 */
public record StrategyBasis(
    String code, String name, String meaning, Origin origin, String originText, String reason) {

  /** Where a trade idea came from. */
  public enum Origin {
    /** The AI judged the live market and took it at that moment. */
    AI_READ("AI market read"),
    /** The AI planned it earlier; it waits, or waited, for its price. */
    AI_PLAN("AI plan made in advance"),
    /** A second try after a quick spike hit the stop-loss (ADR-0060). */
    RE_ENTRY("Second try after a quick stop-out"),
    /** A tested strategy the trader adopted on the Strategies page (ADR-0031). */
    ADOPTED("Your adopted strategy"),
    /** A fixed rule of the app, without the AI (ADR-0130). */
    FIXED_RULE("Fixed rule, not the AI");

    private final String text;

    Origin(String text) {
      this.text = text;
    }

    /** The origin in plain words. */
    public String text() {
      return text;
    }
  }

  /**
   * The basis of a trade made from a setup.
   *
   * @param type the setup type
   * @param origin where the idea came from
   * @param reason the AI's reason, or {@code null}
   * @return the basis, or {@code null} when there is no setup
   */
  public static StrategyBasis of(SetupType type, Origin origin, String reason) {
    return type == null ? null : of(type.name(), StrategyName.of(type), origin, reason);
  }

  /**
   * The basis of a trade made by an adopted strategy, for example "Copper Falcon · Breakout".
   *
   * @param nickname the strategy's own name (ADR-0139), or {@code null} when it has none
   * @param family the strategy's kind
   * @param reason the AI's reason for agreeing, or {@code null}
   * @return the basis
   */
  public static StrategyBasis adopted(String nickname, SetupFamily family, String reason) {
    StrategyName kind = StrategyName.of(family);
    return of(
        family.name(),
        nickname == null ? kind : new StrategyName(nickname + " · " + kind.name(), kind.meaning()),
        Origin.ADOPTED,
        reason);
  }

  /**
   * The basis of an idea the AI suggested that never became a signal, because a rule stopped it.
   *
   * @param judgement the AI's verdict, or {@code null}
   * @return the basis, or {@code null} when the AI suggested no trade
   */
  public static StrategyBasis suggested(SetupJudgement judgement) {
    if (judgement == null || !judgement.trade()) {
      return null;
    }
    String reason = judgement.summary() != null ? judgement.summary() : judgement.reasoning();
    return of(judgement.setupType(), Origin.AI_READ, reason);
  }

  /**
   * One line for a phone, for example "Break and retest (AI market read)".
   *
   * @return name and origin
   */
  public String line() {
    return name + " (" + originText + ")";
  }

  private static StrategyBasis of(String code, StrategyName words, Origin origin, String reason) {
    if (words == null) {
      return null;
    }
    String why = reason == null || reason.isBlank() ? null : reason.strip();
    return new StrategyBasis(code, words.name(), words.meaning(), origin, origin.text(), why);
  }
}
