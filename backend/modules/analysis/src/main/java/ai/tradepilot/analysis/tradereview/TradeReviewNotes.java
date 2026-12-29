package ai.tradepilot.analysis.tradereview;

import ai.tradepilot.analysis.judge.AiCallInfo;

/**
 * What the AI wrote about one closed trade (ADR-0135).
 *
 * @param wentRight what went right, one plain sentence
 * @param wentWrong what went wrong, one plain sentence
 * @param cause the main cause
 * @param lesson one lesson for the next trades
 * @param call the AI call's model and tokens, {@code null} when no call was made
 * @param unavailable why nothing was written ({@code null} when the notes are there)
 */
public record TradeReviewNotes(
    String wentRight,
    String wentWrong,
    TradeCause cause,
    String lesson,
    AiCallInfo call,
    String unavailable) {

  /**
   * Notes that could not be written.
   *
   * @param reason why, in plain words
   * @param call the failed call, or {@code null}
   * @return the notes
   */
  public static TradeReviewNotes unavailable(String reason, AiCallInfo call) {
    return new TradeReviewNotes(null, null, null, null, call, reason);
  }

  /** Returns {@code true} when the AI wrote the notes. */
  public boolean written() {
    return unavailable == null;
  }
}
