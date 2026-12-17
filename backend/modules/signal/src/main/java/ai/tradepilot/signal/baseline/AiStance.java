package ai.tradepilot.signal.baseline;

import ai.tradepilot.analysis.judge.SetupJudgement;

/**
 * The AI's structured answer at one close, in three words (R16). Every valid verdict is exactly one
 * of these; an answer that could not be read is never one of them and cannot trade.
 */
public enum AiStance {
  /** Take a trade now. */
  ENTER,
  /** No trade now, but ready trades armed for later (ADR-0039). */
  WAIT,
  /** No trade and nothing armed. */
  REJECT;

  /**
   * Classifies a validated verdict.
   *
   * @param judgement the AI's verdict
   * @return its stance
   */
  public static AiStance of(SetupJudgement judgement) {
    if (judgement.trade()) {
      return ENTER;
    }
    return judgement.readyTrades().isEmpty() ? REJECT : WAIT;
  }
}
